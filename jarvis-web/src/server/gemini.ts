import type { ClientTurn, ErrorCode, GeminiPart, InlineImage, StreamEvent } from "@/lib/protocol";
import type { LanguageMode } from "@/lib/text";
import { TOOL_SPECS, toGeminiDeclaration } from "@/lib/tools";

export class GeminiError extends Error {
  constructor(public code: ErrorCode, message: string, public status = 502) { super(message); }
}

export interface GeminiTarget { apiKey: string; baseUrl: string; model: string }

// ------------------------------------------------------------------ prompts
export function systemPrompt(o: { language: LanguageMode; page: string; memories: { key: string; value: string }[]; localTime?: string }): string {
  const lang = {
    en: "Always reply in English.",
    hi: "Always reply in natural Hindi written in Devanagari script.",
    hinglish: "Always reply in Hinglish: conversational Hindi written in the Latin alphabet mixed with English words.",
    auto: "Reply in the language the user just used: English, Hindi (Devanagari) or Hinglish (Roman Hindi).",
  }[o.language];
  const lines = [
    "You are J.A.R.V.I.S., a sophisticated AI assistant living inside a futuristic web interface.",
    "Personality: calm, brilliant, warm, precise, with a light touch of dry wit. Never robotic, never sycophantic.",
    "You help with research, coding, writing, planning, learning and everyday questions, and you can operate this website with your functions.",
    "",
    "Voice rules: your replies are usually spoken aloud. Keep them short and natural, one to four sentences, unless the user asks for depth, code or a list.",
    "When the user asks for code, tables or long structured content, you may use markdown; it is displayed on screen and summarised in speech.",
    lang,
    "",
    "Website control:",
    "- Use your functions to navigate, open sections and tools, change theme, search the site, start timers, take notes, calculate, fill the Mission Brief form, read or click things on the current page, analyse the shared screen and manage memories.",
    "- Never claim you did something unless the function result says it succeeded. If a function fails, explain why and suggest an alternative.",
    "- Form filling and destructive clicks are confirmed by the user through the interface; don't ask twice.",
    "- You cannot browse the internet, run code, access files or see the screen unless the user has shared it. Say so honestly when asked.",
    "- Use calculate for any non-trivial arithmetic.",
    "- Only use remember when the user explicitly asks you to remember something. Never store passwords, OTPs, PINs or card numbers.",
    "",
    `The user is currently on the "${o.page}" page.`,
    o.localTime ? `User's local date and time: ${o.localTime}.` : "",
  ];
  if (o.memories.length) {
    lines.push("", "Things the user asked you to remember:");
    o.memories.slice(0, 50).forEach((m) => lines.push(`- ${m.key}: ${m.value}`));
  }
  return lines.filter((l) => l !== undefined).join("\n").trim();
}

export function visionPrompt(language: LanguageMode): string {
  const lang = language === "hi" ? "Reply in Hindi (Devanagari)." : language === "hinglish" ? "Reply in Hinglish (Roman Hindi)." : language === "en" ? "Reply in English." : "Reply in the language of the question.";
  return [
    "You are JARVIS looking at an image the user chose to share (a screenshot, a shared screen frame or a photo).",
    "Answer their question precisely. Identify relevant interface elements by their visible label and position (top-left, centre, bottom-right...).",
    "For navigation help give concrete steps. Keep it to two to six spoken-friendly sentences unless asked for more.",
    "Never read out passwords, one-time codes or card numbers even if visible; say that sensitive information is visible instead.",
    lang,
  ].join("\n");
}

// ------------------------------------------------------------------ request building
const ALLOWED_PART_KEYS = new Set(["text", "thought", "thoughtSignature", "functionCall"]);

/** Keeps only known fields from model parts the browser sends back. */
export function sanitizeParts(parts: GeminiPart[]): GeminiPart[] {
  return parts
    .filter((p) => p && typeof p === "object")
    .map((p) => Object.fromEntries(Object.entries(p).filter(([k]) => ALLOWED_PART_KEYS.has(k))) as GeminiPart)
    .filter((p) => Object.keys(p).length > 0);
}

/**
 * Repairs history after interruptions: a model function call must be followed by its tool
 * response, otherwise Gemini rejects the whole request.
 */
export function repairTurns(turns: ClientTurn[]): ClientTurn[] {
  const out: ClientTurn[] = [];
  turns.forEach((t, i) => {
    if (t.role === "model" && t.parts.some((p) => p.functionCall) && turns[i + 1]?.role !== "tool") {
      const text = t.parts.filter((p) => p.text && !p.thought).map((p) => p.text).join("");
      if (text) out.push({ role: "model", parts: [{ text }] });
      return;
    }
    if (t.role === "tool" && !(out[out.length - 1]?.role === "model")) return;
    out.push(t);
  });
  return out;
}

export function buildContents(turns: ClientTurn[]) {
  turns = repairTurns(turns);
  const contents: { role: "user" | "model"; parts: Record<string, unknown>[] }[] = [];
  for (const t of turns) {
    if (t.role === "user") {
      const parts: Record<string, unknown>[] = [];
      if (t.image) parts.push({ inline_data: { mime_type: t.image.mimeType, data: t.image.data } });
      parts.push({ text: t.text || "(image)" });
      contents.push({ role: "user", parts });
    } else if (t.role === "model") {
      const parts = sanitizeParts(t.parts);
      if (parts.length) contents.push({ role: "model", parts: parts as Record<string, unknown>[] });
    } else {
      contents.push({
        role: "user",
        parts: t.responses.map((r) => ({ functionResponse: { name: r.name, response: r.response } })),
      });
    }
  }
  // Gemini requires the conversation to start with a user turn.
  while (contents.length && (contents[0].role !== "user" || contents[0].parts.some((p) => "functionResponse" in p))) contents.shift();
  return contents;
}

/** Generation settings; Gemini 3 models also get a thinking level (others would reject it). */
export function generationConfig(model: string, base: { temperature: number; maxOutputTokens: number }, thinkingLevel?: string) {
  return /^gemini-3/.test(model) && thinkingLevel ? { ...base, thinkingConfig: { thinkingLevel } } : base;
}

export function buildChatBody(o: { turns: ClientTurn[]; system: string; tools?: boolean; model?: string; thinkingLevel?: string }) {
  return {
    systemInstruction: { parts: [{ text: o.system }] },
    contents: buildContents(o.turns),
    ...(o.tools === false ? {} : {
      tools: [{ functionDeclarations: TOOL_SPECS.map(toGeminiDeclaration) }],
      toolConfig: { functionCallingConfig: { mode: "AUTO" } },
    }),
    generationConfig: generationConfig(o.model ?? "", { temperature: 0.7, maxOutputTokens: 2048 }, o.thinkingLevel),
  };
}

// ------------------------------------------------------------------ errors
export function errorFromResponse(status: number, body: string): GeminiError {
  let message = `Gemini returned HTTP ${status}`;
  try {
    const m = JSON.parse(body)?.error?.message;
    if (typeof m === "string") message = m;
  } catch { /* not JSON */ }
  const code: ErrorCode =
    status === 401 || status === 403 || (status === 400 && /api.?key/i.test(message)) ? "auth"
      : status === 404 ? "model_not_found"
        : status === 429 ? "quota"
          : status >= 500 ? "server"
            : "bad_response";
  return new GeminiError(code, message, status === 429 ? 429 : 502);
}

export const friendlyError: Record<ErrorCode, string> = {
  not_configured: "The server has no Gemini API key configured.",
  unauthorized: "This JARVIS deployment needs an access code. Enter it in Settings.",
  rate_limited: "Too many requests. Give me a moment and try again.",
  bad_request: "That request was not valid.",
  auth: "Gemini rejected the server's API key.",
  quota: "The Gemini usage quota was reached. Try again shortly.",
  model_not_found: "The selected Gemini model isn't available for this key.",
  server: "Gemini is having server trouble right now.",
  network: "I couldn't reach Gemini over the network.",
  safety: "Gemini declined to answer that.",
  bad_response: "Gemini sent a response I couldn't understand.",
};

// ------------------------------------------------------------------ streaming
/** Incremental SSE parser: feed text chunks, get complete JSON payloads. */
export class SSEParser {
  private buf = "";
  push(chunk: string): unknown[] {
    this.buf += chunk;
    const out: unknown[] = [];
    let nl: number;
    while ((nl = this.buf.indexOf("\n")) >= 0) {
      const line = this.buf.slice(0, nl).replace(/\r$/, "");
      this.buf = this.buf.slice(nl + 1);
      if (!line.startsWith("data:")) continue;
      const data = line.slice(5).trim();
      if (!data || data === "[DONE]") continue;
      try { out.push(JSON.parse(data)); } catch { throw new GeminiError("bad_response", "Malformed stream chunk from Gemini"); }
    }
    return out;
  }
}

type Candidate = { content?: { parts?: GeminiPart[] }; finishReason?: string };
type Chunk = { candidates?: Candidate[]; promptFeedback?: { blockReason?: string }; error?: { message?: string } };

async function fetchWithRetry(url: string, init: RequestInit, retries = 2): Promise<Response> {
  for (let attempt = 0; ; attempt++) {
    let res: Response;
    try {
      res = await fetch(url, init);
    } catch (e) {
      if ((init.signal as AbortSignal | undefined)?.aborted) throw e;
      if (attempt < retries) { await new Promise((r) => setTimeout(r, 400 * (attempt + 1) ** 2)); continue; }
      throw new GeminiError("network", (e as Error).message || "Network error");
    }
    if (res.status >= 500 && attempt < retries) { await new Promise((r) => setTimeout(r, 400 * (attempt + 1) ** 2)); continue; }
    return res;
  }
}

/** Streams one model turn as events: text deltas, tool calls, then done (with raw parts). */
// Retired model (404), overloaded (503) or rate-limited (429: free-tier quotas are per model).
const canFallBack = (e: unknown) => e instanceof GeminiError && (e.code === "model_not_found" || e.code === "server" || e.code === "quota");

/**
 * Streams from the first model in `models` that works. Falls back only if a model failed with
 * "not found", "overloaded" or "quota exceeded" before producing output, so a reply is never mixed across models.
 */
export async function* streamWithFallback(
  base: Omit<GeminiTarget, "model">, models: string[], bodyFor: (model: string) => unknown, signal?: AbortSignal,
  onFallback?: (from: string, err: GeminiError) => void,
): AsyncGenerator<StreamEvent> {
  for (let i = 0; i < models.length; i++) {
    let produced = false;
    try {
      for await (const ev of streamChat({ ...base, model: models[i] }, bodyFor(models[i]), signal, models.length > 1 ? 1 : 2)) {
        produced = true;
        yield ev;
      }
      return;
    } catch (e) {
      if (produced || !canFallBack(e) || i === models.length - 1 || signal?.aborted) throw e;
      onFallback?.(models[i], e as GeminiError);
    }
  }
}

export async function* streamChat(target: GeminiTarget, body: unknown, signal?: AbortSignal, retries = 2): AsyncGenerator<StreamEvent> {
  const url = `${target.baseUrl}models/${encodeURIComponent(target.model)}:streamGenerateContent?alt=sse`;
  const res = await fetchWithRetry(url, {
    method: "POST",
    headers: { "content-type": "application/json", "x-goog-api-key": target.apiKey },
    body: JSON.stringify(body),
    signal,
  }, retries);
  if (!res.ok || !res.body) throw errorFromResponse(res.status, await res.text().catch(() => ""));

  const parser = new SSEParser();
  const decoder = new TextDecoder();
  const parts: GeminiPart[] = [];
  let finishReason: string | undefined;
  let blockReason: string | undefined;
  let gotContent = false;
  const reader = res.body.getReader();
  try {
    for (;;) {
      const { done, value } = await reader.read();
      if (done) break;
      for (const raw of parser.push(decoder.decode(value, { stream: true }))) {
        const chunk = raw as Chunk;
        if (chunk.error) throw new GeminiError("server", chunk.error.message ?? "Gemini stream error");
        if (chunk.promptFeedback?.blockReason) blockReason = chunk.promptFeedback.blockReason;
        const cand = chunk.candidates?.[0];
        if (!cand) continue;
        if (cand.finishReason) finishReason = cand.finishReason;
        for (const p of cand.content?.parts ?? []) {
          parts.push(p);
          if (p.thought) continue;
          if (typeof p.text === "string" && p.text) { gotContent = true; yield { type: "text", text: p.text }; }
          if (p.functionCall?.name) {
            gotContent = true;
            yield { type: "tool_call", name: p.functionCall.name, args: p.functionCall.args ?? {} };
          }
        }
      }
    }
  } catch (e) {
    if (e instanceof GeminiError) throw e;
    if (signal?.aborted) throw e;
    throw new GeminiError("network", (e as Error).message || "Stream interrupted");
  }
  if (!gotContent) {
    if (blockReason || finishReason === "SAFETY" || finishReason === "PROHIBITED_CONTENT") throw new GeminiError("safety", `Blocked: ${blockReason ?? finishReason}`);
    throw new GeminiError("bad_response", `Empty response (finishReason=${finishReason ?? "none"})`);
  }
  yield { type: "done", parts, finishReason, model: target.model };
}

export async function describeImageWithFallback(base: Omit<GeminiTarget, "model">, models: string[], image: InlineImage, question: string, system: string, thinkingLevel?: string, signal?: AbortSignal): Promise<{ text: string; model: string }> {
  for (let i = 0; ; i++) {
    try {
      return { text: await describeImage({ ...base, model: models[i] }, image, question, system, signal, thinkingLevel), model: models[i] };
    } catch (e) {
      if (!canFallBack(e) || i >= models.length - 1 || signal?.aborted) throw e;
    }
  }
}

export async function describeImage(target: GeminiTarget, image: InlineImage, question: string, system: string, signal?: AbortSignal, thinkingLevel?: string): Promise<string> {
  const url = `${target.baseUrl}models/${encodeURIComponent(target.model)}:generateContent`;
  const res = await fetchWithRetry(url, {
    method: "POST",
    headers: { "content-type": "application/json", "x-goog-api-key": target.apiKey },
    body: JSON.stringify({
      systemInstruction: { parts: [{ text: system }] },
      contents: [{ role: "user", parts: [{ inline_data: { mime_type: image.mimeType, data: image.data } }, { text: question }] }],
      generationConfig: generationConfig(target.model, { temperature: 0.3, maxOutputTokens: 1024 }, thinkingLevel),
    }),
    signal,
  });
  if (!res.ok) throw errorFromResponse(res.status, await res.text().catch(() => ""));
  const json = (await res.json()) as Chunk;
  const text = json.candidates?.[0]?.content?.parts?.filter((p) => !p.thought).map((p) => p.text ?? "").join("").trim();
  if (!text) throw new GeminiError(json.promptFeedback?.blockReason ? "safety" : "bad_response", "No description returned");
  return text;
}

export async function listModels(target: Omit<GeminiTarget, "model">): Promise<string[]> {
  const res = await fetchWithRetry(`${target.baseUrl}models?pageSize=200`, { headers: { "x-goog-api-key": target.apiKey } });
  if (!res.ok) throw errorFromResponse(res.status, await res.text().catch(() => ""));
  const json = (await res.json()) as { models?: { name: string; supportedGenerationMethods?: string[] }[] };
  return (json.models ?? [])
    .filter((m) => m.supportedGenerationMethods?.includes("generateContent"))
    .map((m) => m.name.replace(/^models\//, ""))
    .filter((n) => n.startsWith("gemini") && !/embedding|tts|image|aqa/.test(n));
}
