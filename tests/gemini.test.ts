import { describe, expect, it } from "vitest";
import { buildGeminiBody, buildSystemPrompt, chunkToEvents, mapUpstreamError, pickModel, SseLineBuffer, validateRequest } from "@/lib/gemini";

describe("request validation", () => {
  const ok = { contents: [{ role: "user", parts: [{ text: "hi" }] }] };
  it("accepts a minimal request", () => {
    const v = validateRequest(ok);
    expect(v.ok).toBe(true);
  });
  it("rejects bad shapes", () => {
    expect(validateRequest(null).ok).toBe(false);
    expect(validateRequest({ contents: [] }).ok).toBe(false);
    expect(validateRequest({ contents: [{ role: "system", parts: [{ text: "x" }] }] }).ok).toBe(false);
    expect(validateRequest({ contents: [{ role: "model", parts: [{ text: "x" }] }] }).ok).toBe(false);
    expect(validateRequest({ contents: [{ role: "user", parts: [{ inlineData: { mimeType: "application/pdf", data: "x" } }] }] }).ok).toBe(false);
    expect(validateRequest({ contents: Array.from({ length: 61 }, () => ({ role: "user", parts: [{ text: "x" }] })) }).ok).toBe(false);
  });
  it("truncates huge text and drops unknown fields", () => {
    const v = validateRequest({ contents: [{ role: "user", parts: [{ text: "a".repeat(20000), evil: 1 }] }] });
    expect(v.ok && v.req.contents[0].parts[0].text!.length).toBe(12000);
    expect(v.ok && (v.req.contents[0].parts[0] as Record<string, unknown>).evil).toBeUndefined();
  });
});

describe("models", () => {
  it("only allows whitelisted models", () => {
    expect(pickModel("gemini-2.5-pro", undefined)).toBe("gemini-2.5-pro");
    expect(pickModel("gpt-9", undefined)).toBe("gemini-2.5-flash");
    expect(pickModel(undefined, "gemini-2.0-flash")).toBe("gemini-2.0-flash");
  });
});

describe("prompt & body", () => {
  it("includes context as data and the tools in chat mode", () => {
    const p = buildSystemPrompt({ page: "tools", memories: ["likes Hinglish"], screenShareActive: true });
    expect(p).toContain("Current page: tools");
    expect(p).toContain("likes Hinglish");
    expect(p).toContain("Screen sharing active: yes");
    const body = buildGeminiBody({ contents: [{ role: "user", parts: [{ text: "hi" }] }], mode: "chat" });
    expect(body.tools).toBeDefined();
    const vision = buildGeminiBody({ contents: [{ role: "user", parts: [{ text: "hi" }] }], mode: "vision" });
    expect(vision.tools).toBeUndefined();
  });
});

describe("stream parsing", () => {
  it("splits SSE lines across chunks", () => {
    const b = new SseLineBuffer();
    expect(b.push('data: {"a":')).toEqual([]);
    expect(b.push('1}\n\ndata: {"b":2}\n')).toEqual(['{"a":1}', '{"b":2}']);
  });
  it("emits text and function calls, hides thoughts", () => {
    const r = chunkToEvents({
      candidates: [{ content: { parts: [{ text: "secret", thought: true }, { text: "Hello" }, { functionCall: { name: "navigate", args: { page: "tools" } }, thoughtSignature: "sig" }] }, finishReason: "STOP" }],
      usageMetadata: { promptTokenCount: 10, candidatesTokenCount: 5, totalTokenCount: 15 },
    });
    expect(r.events).toEqual([
      { type: "text", text: "Hello" },
      { type: "call", part: { functionCall: { name: "navigate", args: { page: "tools" } }, thoughtSignature: "sig" } },
    ]);
    expect(r.finishReason).toBe("STOP");
    expect(r.usage).toEqual({ prompt: 10, output: 5, total: 15 });
  });
  it("reports blocked prompts", () => {
    expect(chunkToEvents({ promptFeedback: { blockReason: "SAFETY" } }).blocked).toBe("SAFETY");
  });
  it("maps upstream errors", () => {
    expect(mapUpstreamError(429, "").code).toBe("quota");
    expect(mapUpstreamError(400, '{"error":{"message":"API key not valid"}}').code).toBe("auth");
    expect(mapUpstreamError(404, "").code).toBe("model");
    expect(mapUpstreamError(500, "").code).toBe("upstream");
  });
});
