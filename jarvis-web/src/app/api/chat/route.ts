import { serverConfig, pickModel } from "@/server/config";
import { GeminiError, buildChatBody, friendlyError, streamChat, systemPrompt } from "@/server/gemini";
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
  const model = pickModel(parsed.model);
  const body = buildChatBody({ turns: parsed.turns, system: systemPrompt(parsed) });
  const upstream = new AbortController();
  req.signal.addEventListener("abort", () => upstream.abort());

  const encoder = new TextEncoder();
  const stream = new ReadableStream<Uint8Array>({
    async start(controller) {
      const send = (e: StreamEvent) => controller.enqueue(encoder.encode(JSON.stringify(e) + "\n"));
      try {
        for await (const ev of streamChat({ apiKey: cfg.apiKey, baseUrl: cfg.baseUrl, model }, body, upstream.signal)) send(ev);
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
