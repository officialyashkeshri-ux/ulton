import { modelChain, serverConfig } from "@/server/config";
import { GeminiError, buildChatBody, friendlyError, streamWithFallback, systemPrompt } from "@/server/gemini";
import { guard, isInvalid, jsonError, parseChatRequest, readJson } from "@/server/guard";
import type { StreamEvent } from "@/lib/protocol";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

/**
 * POST /api/chat: streams one Gemini model turn to the browser as newline-delimited JSON.
 * The browser executes requested website tools and calls again with the results.
 * The API key is only used here, on the server.
 */
export async function POST(req: Request) {
  const blocked = guard(req);
  if (blocked) return blocked;

  let parsed;
  try {
    parsed = parseChatRequest(await readJson(req));
  } catch (e) {
    if (isInvalid(e)) return jsonError("bad_request", e.message, 400);
    throw e;
  }

  const cfg = serverConfig();
  const models = modelChain(parsed.model);
  const system = systemPrompt(parsed);
  const bodyFor = (model: string) => buildChatBody({ turns: parsed.turns, system, model, thinkingLevel: cfg.thinkingLevel });
  const upstream = new AbortController();
  req.signal.addEventListener("abort", () => upstream.abort());

  const encoder = new TextEncoder();
  const stream = new ReadableStream<Uint8Array>({
    async start(controller) {
      const send = (e: StreamEvent) => controller.enqueue(encoder.encode(JSON.stringify(e) + "\n"));
      try {
        const stream = streamWithFallback({ apiKey: cfg.apiKey, baseUrl: cfg.baseUrl }, models, bodyFor, upstream.signal,
          (from, err) => console.warn(`[jarvis] ${from} unavailable (${err.code}: ${err.message.slice(0, 120)}); falling back`));
        for await (const ev of stream) send(ev);
      } catch (e) {
        if (!upstream.signal.aborted) {
          const err = e instanceof GeminiError ? e : new GeminiError("server", (e as Error).message);
          console.error(`[jarvis] chat error ${err.code}: ${err.message}`);
          send({ type: "error", code: err.code, message: friendlyError[err.code] });
        }
      } finally {
        controller.close();
      }
    },
    cancel() { upstream.abort(); },
  });

  return new Response(stream, {
    headers: { "content-type": "application/x-ndjson; charset=utf-8", "cache-control": "no-store", "x-accel-buffering": "no" },
  });
}
