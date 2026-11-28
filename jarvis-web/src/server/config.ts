import "server-only";

/** Server configuration from environment variables. Never imported by client code. */
export function serverConfig() {
  const apiKey = process.env.GEMINI_API_KEY?.trim() ?? "";
  const defaultModel = process.env.GEMINI_MODEL?.trim() || "gemini-2.5-flash";
  const allowed = (process.env.GEMINI_ALLOWED_MODELS ?? "")
    .split(",").map((s) => s.trim()).filter(Boolean);
  return {
    apiKey,
    configured: apiKey.length > 0,
    defaultModel,
    allowedModels: allowed.length ? Array.from(new Set([defaultModel, ...allowed])) : null,
    baseUrl: (process.env.GEMINI_BASE_URL?.trim() || "https://generativelanguage.googleapis.com/v1beta/").replace(/\/?$/, "/"),
    rateLimitPerMinute: Math.max(1, Number(process.env.RATE_LIMIT_PER_MINUTE) || 30),
    accessCode: process.env.JARVIS_ACCESS_CODE?.trim() || "",
  };
}

/** A model name is usable if it is the default or on the allow-list (or no list is set and it looks like Gemini). */
export function pickModel(requested: string | undefined): string {
  const c = serverConfig();
  if (!requested) return c.defaultModel;
  if (!/^[a-z0-9.\-]{3,60}$/i.test(requested)) return c.defaultModel;
  if (c.allowedModels) return c.allowedModels.includes(requested) ? requested : c.defaultModel;
  return requested.startsWith("gemini") ? requested : c.defaultModel;
}
