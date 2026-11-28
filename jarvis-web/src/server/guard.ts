import "server-only";
import { LIMITS, type ChatRequest, type ClientTurn, type ErrorCode, type VisionRequest } from "@/lib/protocol";
import type { LanguageMode } from "@/lib/text";
import { serverConfig } from "./config";

// ------------------------------------------------------------------ rate limiting
const hits = new Map<string, number[]>();

/** Sliding-window limiter per client IP (in memory, per server instance). */
export function rateLimit(ip: string, perMinute = serverConfig().rateLimitPerMinute, now = Date.now()): { ok: boolean; retryAfter: number } {
  const windowStart = now - 60_000;
  const list = (hits.get(ip) ?? []).filter((t) => t > windowStart);
  if (list.length >= perMinute) {
    hits.set(ip, list);
    return { ok: false, retryAfter: Math.ceil((list[0] + 60_000 - now) / 1000) };
  }
  list.push(now);
  hits.set(ip, list);
  if (hits.size > 5000) for (const [k, v] of hits) if (!v.some((t) => t > windowStart)) hits.delete(k);
  return { ok: true, retryAfter: 0 };
}

export function clientIp(req: Request): string {
  return req.headers.get("x-forwarded-for")?.split(",")[0]?.trim() || req.headers.get("x-real-ip") || "local";
}

export function jsonError(code: ErrorCode, message: string, status: number, extra: Record<string, string> = {}) {
  return new Response(JSON.stringify({ error: { code, message } }), {
    status,
    headers: { "content-type": "application/json", "cache-control": "no-store", ...extra },
  });
}

/** Shared checks for AI endpoints: key configured, access code, rate limit. */
export function guard(req: Request): Response | null {
  const cfg = serverConfig();
  if (!cfg.configured) return jsonError("not_configured", "The server has no GEMINI_API_KEY configured.", 503);
  if (cfg.accessCode && req.headers.get("x-jarvis-access") !== cfg.accessCode) {
    return jsonError("unauthorized", "This JARVIS deployment requires an access code (Settings → Access code).", 401);
  }
  const rl = rateLimit(clientIp(req));
  if (!rl.ok) return jsonError("rate_limited", `Too many requests. Try again in ${rl.retryAfter}s.`, 429, { "retry-after": String(rl.retryAfter) });
  return null;
}

// ------------------------------------------------------------------ validation
class Invalid extends Error {}
const isObj = (v: unknown): v is Record<string, unknown> => !!v && typeof v === "object" && !Array.isArray(v);
const str = (v: unknown, max: number, field: string) => {
  if (typeof v !== "string") throw new Invalid(`${field} must be a string`);
  if (v.length > max) throw new Invalid(`${field} is too long`);
  return v;
};
const LANGS: LanguageMode[] = ["auto", "en", "hi", "hinglish"];
const MIME = ["image/jpeg", "image/png", "image/webp"] as const;

function image(v: unknown) {
  if (!isObj(v)) throw new Invalid("image must be an object");
  const mimeType = v.mimeType as (typeof MIME)[number];
  if (!MIME.includes(mimeType)) throw new Invalid("unsupported image type");
  const data = str(v.data, LIMITS.maxImageBase64, "image.data");
  if (!/^[A-Za-z0-9+/=]+$/.test(data)) throw new Invalid("image.data must be base64");
  return { mimeType, data };
}

function turn(v: unknown, i: number): ClientTurn {
  if (!isObj(v)) throw new Invalid(`turn ${i} invalid`);
  if (v.role === "user") return { role: "user", text: str(v.text ?? "", LIMITS.maxTextChars, "text"), ...(v.image ? { image: image(v.image) } : {}) };
  if (v.role === "model") {
    if (!Array.isArray(v.parts) || v.parts.length > 40) throw new Invalid(`turn ${i} parts invalid`);
    return { role: "model", parts: v.parts as ClientTurn extends { parts: infer P } ? P : never };
  }
  if (v.role === "tool") {
    if (!Array.isArray(v.responses) || v.responses.length > 10) throw new Invalid(`turn ${i} responses invalid`);
    return {
      role: "tool",
      responses: v.responses.map((r) => {
        if (!isObj(r) || !isObj(r.response)) throw new Invalid("tool response invalid");
        return { name: str(r.name, 64, "tool name"), response: r.response };
      }),
    };
  }
  throw new Invalid(`turn ${i} has unknown role`);
}

export function parseChatRequest(body: unknown): ChatRequest {
  if (!isObj(body)) throw new Invalid("body must be an object");
  if (!Array.isArray(body.turns) || body.turns.length === 0) throw new Invalid("turns required");
  const turns = body.turns.slice(-LIMITS.maxTurns).map(turn);
  const language = LANGS.includes(body.language as LanguageMode) ? (body.language as LanguageMode) : "auto";
  const memories = Array.isArray(body.memories)
    ? body.memories.slice(0, LIMITS.maxMemories).filter(isObj).map((m) => ({ key: str(m.key, 100, "memory key"), value: str(m.value, 500, "memory value") }))
    : [];
  return {
    turns,
    language,
    memories,
    page: typeof body.page === "string" ? body.page.slice(0, 40) : "command",
    model: typeof body.model === "string" ? body.model : undefined,
    localTime: typeof body.localTime === "string" ? body.localTime.slice(0, 80) : undefined,
  };
}

export function parseVisionRequest(body: unknown): VisionRequest {
  if (!isObj(body)) throw new Invalid("body must be an object");
  return {
    image: image(body.image),
    question: str(body.question, 2000, "question") || "Describe this image.",
    language: LANGS.includes(body.language as LanguageMode) ? (body.language as LanguageMode) : "auto",
    model: typeof body.model === "string" ? body.model : undefined,
  };
}

export async function readJson(req: Request): Promise<unknown> {
  const len = Number(req.headers.get("content-length") ?? 0);
  if (len > LIMITS.maxBodyBytes) throw new Invalid("request too large");
  const text = await req.text();
  if (text.length > LIMITS.maxBodyBytes) throw new Invalid("request too large");
  try { return JSON.parse(text); } catch { throw new Invalid("invalid JSON"); }
}

export const isInvalid = (e: unknown): e is Error => e instanceof Invalid;
