import { modelChain, serverConfig } from "@/server/config";
import { GeminiError, describeImageWithFallback, friendlyError, visionPrompt } from "@/server/gemini";
import { guard, isInvalid, jsonError, parseVisionRequest, readJson } from "@/server/guard";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

/** POST /api/vision: answers a question about an image (screen-share frame or upload). Nothing is stored. */
export async function POST(req: Request) {
  const blocked = guard(req);
  if (blocked) return blocked;
  let parsed;
  try {
    parsed = parseVisionRequest(await readJson(req));
  } catch (e) {
    if (isInvalid(e)) return jsonError("bad_request", e.message, 400);
    throw e;
  }
  const cfg = serverConfig();
  try {
    const { text, model } = await describeImageWithFallback(
      { apiKey: cfg.apiKey, baseUrl: cfg.baseUrl }, modelChain(parsed.model),
      parsed.image, parsed.question, visionPrompt(parsed.language), cfg.thinkingLevel, req.signal,
    );
    return Response.json({ answer: text, model }, { headers: { "cache-control": "no-store" } });
  } catch (e) {
    const err = e instanceof GeminiError ? e : new GeminiError("server", (e as Error).message);
    console.error(`[jarvis] vision error ${err.code}: ${err.message}`);
    return jsonError(err.code, friendlyError[err.code], err.status);
  }
}
