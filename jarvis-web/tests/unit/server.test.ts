import { afterEach, describe, expect, it, vi } from "vitest";
import { GeminiError, SSEParser, buildChatBody, buildContents, errorFromResponse, repairTurns, sanitizeParts, streamChat, systemPrompt } from "@/server/gemini";
import { parseChatRequest, rateLimit } from "@/server/guard";
import { pickModel } from "@/server/config";
import type { ClientTurn, StreamEvent } from "@/lib/protocol";

const sse = (...chunks: object[]) => chunks.map((c) => `data: ${JSON.stringify(c)}\r\n\r\n`).join("");
const target = { apiKey: "k", baseUrl: "https://example.test/v1beta/", model: "gemini-test" };

function mockFetch(responses: (() => Response)[]) {
  const calls: { url: string; init: RequestInit }[] = [];
  vi.stubGlobal("fetch", vi.fn(async (url: string, init: RequestInit) => {
    calls.push({ url, init });
    const next = responses.shift();
    if (!next) throw new TypeError("fetch failed");
    return next();
  }));
  return calls;
}
async function collect(gen: AsyncGenerator<StreamEvent>) { const out: StreamEvent[] = []; for await (const e of gen) out.push(e); return out; }
afterEach(() => { vi.unstubAllGlobals(); vi.unstubAllEnvs(); });

describe("SSE parsing", () => {
  it("handles split chunks and CRLF", () => {
    const p = new SSEParser();
    expect(p.push('data: {"a":')).toEqual([]);
    expect(p.push('1}\r\n\r\ndata: {"b":2}\n')).toEqual([{ a: 1 }, { b: 2 }]);
    expect(() => p.push("data: {oops}\n")).toThrow(GeminiError);
  });
});

describe("streamChat", () => {
  it("streams text, tool calls and raw parts with thought signatures; key only in header", async () => {
    const calls = mockFetch([() => new Response(sse(
      { candidates: [{ content: { parts: [{ text: "Switching " }] } }] },
      { candidates: [{ content: { parts: [{ functionCall: { name: "set_theme", args: { theme: "crimson" } }, thoughtSignature: "sig" }] }, finishReason: "STOP" }] },
    ))]);
    const ev = await collect(streamChat(target, {}));
    expect(ev[0]).toEqual({ type: "text", text: "Switching " });
    expect(ev[1]).toEqual({ type: "tool_call", name: "set_theme", args: { theme: "crimson" } });
    const done = ev[2] as Extract<StreamEvent, { type: "done" }>;
    expect(done.parts[1].thoughtSignature).toBe("sig");
    expect(calls[0].url).toBe("https://example.test/v1beta/models/gemini-test:streamGenerateContent?alt=sse");
    expect(calls[0].url).not.toContain("k&");
    expect((calls[0].init.headers as Record<string, string>)["x-goog-api-key"]).toBe("k");
  });

  it("retries server errors then succeeds", async () => {
    const calls = mockFetch([() => new Response("", { status: 503 }), () => new Response(sse({ candidates: [{ content: { parts: [{ text: "ok" }] } }] }))]);
    const ev = await collect(streamChat(target, {}));
    expect(ev[0]).toEqual({ type: "text", text: "ok" });
    expect(calls.length).toBe(2);
  });

  it("classifies failures", async () => {
    mockFetch([() => new Response(JSON.stringify({ error: { message: "API key not valid" } }), { status: 400 })]);
    await expect(collect(streamChat(target, {}))).rejects.toMatchObject({ code: "auth" });
    mockFetch([() => new Response("{}", { status: 429 })]);
    await expect(collect(streamChat(target, {}))).rejects.toMatchObject({ code: "quota" });
    mockFetch([() => new Response("{}", { status: 404 })]);
    await expect(collect(streamChat(target, {}))).rejects.toMatchObject({ code: "model_not_found" });
    mockFetch([() => new Response(sse({ promptFeedback: { blockReason: "SAFETY" } }))]);
    await expect(collect(streamChat(target, {}))).rejects.toMatchObject({ code: "safety" });
    mockFetch([]); // every attempt fails at network level
    await expect(collect(streamChat(target, {}))).rejects.toMatchObject({ code: "network" });
  });

  it("maps error bodies", () => {
    expect(errorFromResponse(403, "").code).toBe("auth");
    expect(errorFromResponse(500, "").code).toBe("server");
    expect(errorFromResponse(429, "").status).toBe(429);
  });
});

describe("request building", () => {
  const turns: ClientTurn[] = [
    { role: "user", text: "make it red" },
    { role: "model", parts: [{ functionCall: { name: "set_theme", args: { theme: "crimson" } }, thoughtSignature: "s" }] },
    { role: "tool", responses: [{ name: "set_theme", response: { success: true } }] },
    { role: "model", parts: [{ text: "Done." }] },
    { role: "user", text: "what is this", image: { mimeType: "image/jpeg", data: "AAAA" } },
  ];
  it("builds Gemini contents with function responses and inline images", () => {
    const c = buildContents(turns);
    expect(c.map((x) => x.role)).toEqual(["user", "model", "user", "model", "user"]);
    expect(c[2].parts[0]).toEqual({ functionResponse: { name: "set_theme", response: { success: true } } });
    expect(c[4].parts[0]).toEqual({ inline_data: { mime_type: "image/jpeg", data: "AAAA" } });
    const body = buildChatBody({ turns, system: "sys" }) as { tools: { functionDeclarations: unknown[] }[] };
    expect(body.tools[0].functionDeclarations.length).toBeGreaterThan(10);
  });
  it("repairs interrupted tool calls and strips unknown part fields", () => {
    const broken: ClientTurn[] = [
      { role: "user", text: "a" },
      { role: "model", parts: [{ text: "On it", functionCall: { name: "navigate", args: {} } }] },
      { role: "user", text: "b" },
    ];
    expect(repairTurns(broken)).toEqual([{ role: "user", text: "a" }, { role: "model", parts: [{ text: "On it" }] }, { role: "user", text: "b" }]);
    expect(sanitizeParts([{ text: "x", evil: "y" } as never])).toEqual([{ text: "x" }]);
  });
  it("includes language, page and memories in the system prompt", () => {
    const p = systemPrompt({ language: "hinglish", page: "tools", memories: [{ key: "editor", value: "vim" }] });
    expect(p).toContain("Hinglish");
    expect(p).toContain('"tools" page');
    expect(p).toContain("editor: vim");
  });
});

describe("guards", () => {
  it("validates chat requests", () => {
    expect(() => parseChatRequest({})).toThrow();
    expect(() => parseChatRequest({ turns: [{ role: "hacker" }] })).toThrow();
    expect(() => parseChatRequest({ turns: [{ role: "user", text: "x".repeat(9000) }] })).toThrow(/too long/);
    expect(() => parseChatRequest({ turns: [{ role: "user", text: "hi", image: { mimeType: "text/html", data: "AA" } }] })).toThrow(/unsupported/);
    const ok = parseChatRequest({ turns: [{ role: "user", text: "hi" }], language: "klingon", memories: [{ key: "a", value: "b" }] });
    expect(ok.language).toBe("auto");
    expect(ok.memories).toEqual([{ key: "a", value: "b" }]);
  });
  it("rate limits per IP", () => {
    const now = 1_000_000;
    for (let i = 0; i < 3; i++) expect(rateLimit("1.2.3.4", 3, now + i).ok).toBe(true);
    expect(rateLimit("1.2.3.4", 3, now + 10).ok).toBe(false);
    expect(rateLimit("5.6.7.8", 3, now + 10).ok).toBe(true);
    expect(rateLimit("1.2.3.4", 3, now + 61_000).ok).toBe(true);
  });
  it("only allows configured models", () => {
    vi.stubEnv("GEMINI_MODEL", "gemini-2.5-flash");
    vi.stubEnv("GEMINI_ALLOWED_MODELS", "gemini-2.5-pro");
    expect(pickModel("gemini-2.5-pro")).toBe("gemini-2.5-pro");
    expect(pickModel("gemini-ultra-secret")).toBe("gemini-2.5-flash");
    expect(pickModel("../../etc")).toBe("gemini-2.5-flash");
  });
});

describe("endpoint guard", () => {
  it("refuses when no key is configured, and enforces the access code", async () => {
    const { guard } = await import("@/server/guard");
    vi.stubEnv("GEMINI_API_KEY", "");
    expect(guard(new Request("http://x/api/chat"))?.status).toBe(503);
    vi.stubEnv("GEMINI_API_KEY", "k");
    vi.stubEnv("JARVIS_ACCESS_CODE", "open-sesame");
    const denied = guard(new Request("http://x/api/chat", { headers: { "x-forwarded-for": "9.9.9.9" } }));
    expect(denied?.status).toBe(401);
    expect(await denied!.text()).not.toContain("open-sesame");
    expect(guard(new Request("http://x/api/chat", { headers: { "x-jarvis-access": "open-sesame", "x-forwarded-for": "9.9.9.9" } }))).toBeNull();
  });
});

describe("model fallback and thinking", () => {
  it("falls back when a model is retired or overloaded, never mid-reply", async () => {
    const { streamWithFallback } = await import("@/server/gemini");
    const calls = mockFetch([
      () => new Response(JSON.stringify({ error: { message: "models/gemini-2.5-flash is no longer available to new users" } }), { status: 404 }),
      () => new Response("{}", { status: 503 }),
      () => new Response("{}", { status: 503 }),
      () => new Response(JSON.stringify({ error: { message: "You exceeded your current quota" } }), { status: 429 }),
      () => new Response(sse({ candidates: [{ content: { parts: [{ text: "Hi" }] } }] })),
    ]);
    const fellBack: string[] = [];
    const ev = await collect(streamWithFallback({ apiKey: "k", baseUrl: "https://x/" }, ["old", "busy", "limited", "good"], () => ({}), undefined, (m) => fellBack.push(m)));
    expect(ev[0]).toEqual({ type: "text", text: "Hi" });
    expect((ev[1] as { model: string }).model).toBe("good");
    expect(fellBack).toEqual(["old", "busy", "limited"]);
    expect(calls.map((c) => c.url.split("/models/")[1].split(":")[0])).toEqual(["old", "busy", "busy", "limited", "good"]);
  });
  it("does not fall back on auth errors", async () => {
    const { streamWithFallback } = await import("@/server/gemini");
    mockFetch([() => new Response(JSON.stringify({ error: { message: "API key not valid" } }), { status: 400 })]);
    await expect(collect(streamWithFallback({ apiKey: "k", baseUrl: "https://x/" }, ["a", "b"], () => ({})))).rejects.toMatchObject({ code: "auth" });
  });
  it("sends a thinking level only to Gemini 3 models", async () => {
    const { generationConfig } = await import("@/server/gemini");
    expect(generationConfig("gemini-3.5-flash", { temperature: 1, maxOutputTokens: 10 }, "low")).toHaveProperty("thinkingConfig.thinkingLevel", "low");
    expect(generationConfig("gemini-2.5-flash", { temperature: 1, maxOutputTokens: 10 }, "low")).not.toHaveProperty("thinkingConfig");
  });
});
