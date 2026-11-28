import { NextRequest } from "next/server";
import { buildGeminiBody, chunkToEvents, mapUpstreamError, MAX_BODY_BYTES, pickModel, SseLineBuffer, validateRequest } from "@/lib/gemini";
import { rateLimit } from "@/lib/rateLimit";
import type { StreamEvent } from "@/lib/types";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";
export const maxDuration = 60;

const API_BASE = process.env.GEMINI_API_BASE || "https://generativelanguage.googleapis.com";

function json(status: number, code: string, message: string, extra: Record<string, string> = {}) {
  return new Response(JSON.stringify({ type: "error", code, message }), {
    status,
    headers: { "content-type": "application/json", "cache-control": "no-store", ...extra },
  });
}

function sameOrigin(req: NextRequest): boolean {
  const origin = req.headers.get("origin");
  if (!origin) return true; // same-origin fetches from some browsers omit Origin
  try {
    return new URL(origin).host === req.headers.get("host");
  } catch {
    return false;
  }
}

export async function POST(req: NextRequest) {
  if (!sameOrigin(req)) return json(403, "forbidden", "Cross-origin requests are not allowed.");

  const key = process.env.GEMINI_API_KEY;
  if (!key) return json(503, "no_key", "The server has no GEMINI_API_KEY configured. Add it in your hosting environment variables.");

  const ip = (req.headers.get("x-forwarded-for") ?? "").split(",")[0].trim() || req.headers.get("x-real-ip") || "local";
  const limit = Number(process.env.RATE_LIMIT_PER_MINUTE) || 30;
  const rl = rateLimit(ip, limit);
  if (!rl.ok) return json(429, "rate_limited", `Too many requests. Try again in ${rl.retryAfter}s.`, { "retry-after": String(rl.retryAfter) });

  const raw = await req.text();
  if (raw.length > MAX_BODY_BYTES) return json(413, "bad_request", "Request too large. Use a smaller image.");
  let parsed: unknown;
  try {
    parsed = JSON.parse(raw);
  } catch {
    return json(400, "bad_request", "Invalid JSON.");
  }
  const v = validateRequest(parsed);
  if (!v.ok) return json(400, "bad_request", v.error);

  const model = pickModel(v.req.model, process.env.GEMINI_MODEL);
  const url = `${API_BASE}/v1beta/models/${model}:streamGenerateContent?alt=sse`;

  let upstream: Response;
  try {
    upstream = await fetch(url, {
      method: "POST",
      headers: { "content-type": "application/json", "x-goog-api-key": key },
      body: JSON.stringify(buildGeminiBody(v.req)),
      signal: req.signal,
    });
  } catch {
    return json(502, "network", "The server couldn't reach Gemini.");
  }
  if (!upstream.ok || !upstream.body) {
    const e = mapUpstreamError(upstream.status, await upstream.text().catch(() => ""));
    return json(upstream.status === 429 ? 429 : 502, e.code, e.message);
  }

  const encoder = new TextEncoder();
  const decoder = new TextDecoder();
  const reader = upstream.body.getReader();
  const lines = new SseLineBuffer();

  const stream = new ReadableStream<Uint8Array>({
    async start(controller) {
      const send = (e: StreamEvent) => controller.enqueue(encoder.encode(JSON.stringify(e) + "\n"));
      let finishReason: string | undefined;
      let usage: { prompt?: number; output?: number; total?: number } | undefined;
      let produced = false;
      try {
        for (;;) {
          const { value, done } = await reader.read();
          if (done) break;
          for (const payload of lines.push(decoder.decode(value, { stream: true }))) {
            let chunk: unknown;
            try { chunk = JSON.parse(payload); } catch { continue; }
            const r = chunkToEvents(chunk);
            if (r.blocked && !produced) {
              send({ type: "error", code: "blocked", message: `Gemini declined to answer that (${r.blocked}).` });
            }
            for (const e of r.events) { produced = true; send(e); }
            if (r.finishReason) finishReason = r.finishReason;
            if (r.usage) usage = r.usage;
          }
        }
        if (!produced && finishReason === "SAFETY") send({ type: "error", code: "blocked", message: "Gemini blocked that response for safety." });
        send({ type: "done", finishReason, usage, model });
      } catch {
        send({ type: "error", code: "network", message: "The connection to Gemini dropped." });
      } finally {
        controller.close();
      }
    },
    cancel() {
      reader.cancel().catch(() => {});
    },
  });

  return new Response(stream, {
    headers: {
      "content-type": "application/x-ndjson; charset=utf-8",
      "cache-control": "no-store",
      "x-accel-buffering": "no",
    },
  });
}
