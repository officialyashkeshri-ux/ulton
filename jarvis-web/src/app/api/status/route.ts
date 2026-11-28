import { serverConfig } from "@/server/config";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

/** GET /api/status: whether the AI brain is configured. Never reveals the key itself. */
export async function GET() {
  const c = serverConfig();
  return Response.json(
    { configured: c.configured, defaultModel: c.defaultModel, accessCodeRequired: Boolean(c.accessCode), time: new Date().toISOString() },
    { headers: { "cache-control": "no-store" } },
  );
}
