import "server-only";

/** Server configuration from environment variables. Never imported by client code. */
export function serverConfig() {
  const apiKey = process.env.GEMINI_API_KEY?.trim() ?? "";
  // gemini-2.5-* is retired for new API keys (verified live, Nov 2026); 3.5 Flash is fast with low thinking.
  const defaultModel = process.env.GEMINI_MODEL?.trim() || "gemini-3.5-flash";
  const fallbacks = (process.env.GEMINI_FALLBACK_MODELS ?? "gemini-3-flash-preview")
    .split(",").map((s) => s.trim()).filter(Boolean);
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
    fallbackModels: fallbacks,
    /** Gemini 3 thinking level: "minimal" | "low" | "medium" | "high". Low keeps voice replies quick. */
    thinkingLevel: process.env.GEMINI_THINKING_LEVEL?.trim() || "low",
  };
}

/**
 * Models to try in order: the requested/default one, then the fallbacks. Used when a model is
 * retired for this key (404) or overloaded (503) before it produced any output.
 */
export function modelChain(requested: string | undefined): string[] {
  const c = serverConfig();
  return Array.from(new Set([pickModel(requested), c.defaultModel, ...c.fallbackModels]));
}

/** A model name is usable if it is the default or on the allow-list (or no list is set and it looks like Gemini). */
export function pickModel(requested: string | undefined): string {
  const c = serverConfig();
  if (!requested) return c.defaultModel;
  if (!/^[a-z0-9.\-]{3,60}$/i.test(requested)) return c.defaultModel;
  if (c.allowedModels) return c.allowedModels.includes(requested) ? requested : c.defaultModel;
  return requested.startsWith("gemini") ? requested : c.defaultModel;
}
