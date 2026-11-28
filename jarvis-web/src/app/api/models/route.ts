import { serverConfig } from "@/server/config";
import { GeminiError, friendlyError, listModels } from "@/server/gemini";
import { guard, jsonError } from "@/server/guard";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

/** GET /api/models: models the user may choose (server allow-list, or what the key can use). */
export async function GET(req: Request) {
  const cfg = serverConfig();
  if (cfg.allowedModels) return Response.json({ models: cfg.allowedModels, default: cfg.defaultModel });
  const blocked = guard(req);
  if (blocked) return blocked;
  try {
    const models = await listModels({ apiKey: cfg.apiKey, baseUrl: cfg.baseUrl });
    return Response.json({ models: Array.from(new Set([cfg.defaultModel, ...models])), default: cfg.defaultModel });
  } catch (e) {
    const err = e instanceof GeminiError ? e : new GeminiError("server", (e as Error).message);
    return jsonError(err.code, friendlyError[err.code], err.status);
  }
}
