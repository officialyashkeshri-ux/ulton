import { ALLOWED_MODELS } from "@/lib/types";
import { pickModel } from "@/lib/gemini";

export const dynamic = "force-dynamic";

/** Tells the browser whether the AI brain is configured — never reveals the key. */
export async function GET() {
  return Response.json(
    {
      geminiConfigured: Boolean(process.env.GEMINI_API_KEY),
      defaultModel: pickModel(undefined, process.env.GEMINI_MODEL),
      models: ALLOWED_MODELS,
      serverTime: new Date().toISOString(),
    },
    { headers: { "cache-control": "no-store" } },
  );
}
