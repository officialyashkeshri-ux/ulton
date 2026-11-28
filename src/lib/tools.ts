// The fixed set of website actions Gemini may request. Shared by server (declarations)
// and browser (validation before execution). Unknown tools or bad arguments are rejected.

export const PAGES = ["home", "chat", "commands", "vision", "memory", "tools", "contact", "settings"] as const;
export type PageId = (typeof PAGES)[number];

export const PAGE_PATHS: Record<PageId, string> = {
  home: "/",
  chat: "/chat",
  commands: "/commands",
  vision: "/vision",
  memory: "/memory",
  tools: "/tools",
  contact: "/contact",
  settings: "/settings",
};

export const SECTIONS = {
  status: "home",
  activity: "commands",
  "command-center": "commands",
  help: "commands",
  conversation: "chat",
  history: "chat",
  memories: "memory",
  voice: "settings",
  model: "settings",
  timer: "tools",
  calculator: "tools",
  notes: "tools",
  converter: "tools",
  "contact-form": "contact",
  "screen-share": "vision",
  "image-upload": "vision",
} as const satisfies Record<string, PageId>;
export type SectionId = keyof typeof SECTIONS;

export const ACCENTS = ["cyan", "blue", "crimson", "gold", "emerald", "violet"] as const;
export type Accent = (typeof ACCENTS)[number];

export const TOOLS_LIST = ["timer", "calculator", "notes", "converter"] as const;

const S = (description: string) => ({ type: "STRING", description });
const I = (description: string) => ({ type: "INTEGER", description });
const N = (description: string) => ({ type: "NUMBER", description });
const E = (description: string, values: readonly string[]) => ({ type: "STRING", description, enum: [...values] });

function fn(name: string, description: string, properties?: Record<string, unknown>, required: string[] = []) {
  const d: Record<string, unknown> = { name, description };
  if (properties && Object.keys(properties).length) {
    d.parameters = { type: "OBJECT", properties, ...(required.length ? { required } : {}) };
  }
  return d;
}

export const TOOL_DECLARATIONS = [
  fn("navigate", "Go to a page of the JARVIS website.", { page: E("Page id", PAGES) }, ["page"]),
  fn("open_section", "Open and scroll to a specific dashboard section.", { section: E("Section id", Object.keys(SECTIONS)) }, ["section"]),
  fn("set_theme", "Change the website's accent colour theme and particle intensity.", {
    accent: E("Accent colour", ACCENTS),
    particles: E("Background particle intensity", ["off", "low", "high"]),
  }),
  fn("search_site", "Search the website's pages and help content.", { query: S("What to look for") }, ["query"]),
  fn("open_tool", "Open one of the website's built-in tools.", { tool: E("Tool", TOOLS_LIST) }, ["tool"]),
  fn("start_timer", "Start a countdown timer in the Tools page (it beeps when done).", { seconds: I("Duration in seconds"), label: S("Optional label") }, ["seconds"]),
  fn("calculate", "Evaluate an arithmetic expression exactly (+ - * / ^ % parentheses, sqrt, sin, cos, tan, log, ln, pi, e).", { expression: S("Expression") }, ["expression"]),
  fn("convert_units", "Convert between units (length, weight, temperature, data size, time).", {
    value: N("Number to convert"),
    from: S("Unit to convert from, e.g. km, mi, kg, lb, c, f, gb, mb, h, min"),
    to: S("Unit to convert to"),
  }, ["value", "from", "to"]),
  fn("add_note", "Save a quick note in the Notes tool.", { text: S("Note text") }, ["text"]),
  fn("fill_contact_form", "Fill the contact form fields. The user is asked to confirm first.", {
    name: S("Name"), email: S("Email"), subject: S("Subject"), message: S("Message"),
  }),
  fn("submit_contact_form", "Submit the contact form as currently filled. The user is asked to confirm first."),
  fn("remember", "Save something the user explicitly asked you to remember.", { fact: S("What to remember") }, ["fact"]),
  fn("forget", "Delete a saved memory that matches the text.", { match: S("Text of the memory to delete") }, ["match"]),
  fn("scroll_page", "Scroll the current page.", { direction: E("Direction", ["up", "down", "top", "bottom"]) }, ["direction"]),
  fn("read_page", "Get the visible text of the current page."),
  fn("look_at_screen", "Look at the screen: the shared screen if screen sharing is active, otherwise a snapshot of this website. Use for explaining what is visible, reading text or finding buttons.", {
    question: S("What the user wants to know"),
  }, ["question"]),
  fn("set_voice", "Change JARVIS's voice settings.", {
    rate: N("Speaking speed 0.5-2"),
    language: E("Recognition language", ["en-IN", "hi-IN", "en-US", "en-GB"]),
  }),
  fn("set_conversation_mode", "Change how JARVIS listens.", { mode: E("Mode", ["push-to-talk", "continuous", "wake-word"]) }, ["mode"]),
  fn("clear_conversation", "Clear the conversation history. The user is asked to confirm first."),
  fn("open_link", "Open an external https link in a new tab. The user is asked to confirm first.", { url: S("https URL") }, ["url"]),
  fn("get_time", "Get the user's current local date and time."),
];

export const TOOL_NAMES = TOOL_DECLARATIONS.map((t) => t.name as string);

/** Tools that always require an explicit confirmation click/voice "yes". */
export const CONFIRM_TOOLS = new Set(["fill_contact_form", "submit_contact_form", "clear_conversation", "open_link"]);

export type ToolArgs = Record<string, unknown>;

/** Validates model-supplied arguments. Returns cleaned args or an error. */
export function validateToolCall(name: string, args: ToolArgs = {}): { ok: true; args: ToolArgs } | { ok: false; error: string } {
  if (!TOOL_NAMES.includes(name)) return { ok: false, error: `Unknown tool "${name}".` };
  const str = (k: string, max = 2000) => (typeof args[k] === "string" ? (args[k] as string).trim().slice(0, max) : undefined);
  const num = (k: string) => (typeof args[k] === "number" && isFinite(args[k] as number) ? (args[k] as number) : typeof args[k] === "string" && args[k] !== "" && isFinite(Number(args[k])) ? Number(args[k]) : undefined);
  const oneOf = <T extends string>(k: string, list: readonly T[]) => {
    const v = str(k)?.toLowerCase();
    return v && (list as readonly string[]).includes(v) ? (v as T) : undefined;
  };
  switch (name) {
    case "navigate": {
      const page = oneOf("page", PAGES);
      return page ? { ok: true, args: { page } } : { ok: false, error: "Unknown page." };
    }
    case "open_section": {
      const section = oneOf("section", Object.keys(SECTIONS));
      return section ? { ok: true, args: { section } } : { ok: false, error: "Unknown section." };
    }
    case "set_theme": {
      const accent = oneOf("accent", ACCENTS);
      const particles = oneOf("particles", ["off", "low", "high"] as const);
      return accent || particles ? { ok: true, args: { accent, particles } } : { ok: false, error: "Give an accent or particle level." };
    }
    case "search_site":
    case "look_at_screen": {
      const k = name === "search_site" ? "query" : "question";
      const v = str(k, 500);
      return v ? { ok: true, args: { [k]: v } } : { ok: false, error: `${k} is required.` };
    }
    case "open_tool": {
      const tool = oneOf("tool", TOOLS_LIST);
      return tool ? { ok: true, args: { tool } } : { ok: false, error: "Unknown tool." };
    }
    case "start_timer": {
      const s = num("seconds");
      if (s === undefined || s < 1 || s > 86400) return { ok: false, error: "Timer must be 1 second to 24 hours." };
      return { ok: true, args: { seconds: Math.round(s), label: str("label", 60) } };
    }
    case "calculate": {
      const e = str("expression", 300);
      return e ? { ok: true, args: { expression: e } } : { ok: false, error: "expression is required." };
    }
    case "convert_units": {
      const value = num("value");
      const from = str("from", 20);
      const to = str("to", 20);
      return value !== undefined && from && to ? { ok: true, args: { value, from, to } } : { ok: false, error: "value, from and to are required." };
    }
    case "add_note": {
      const text = str("text", 2000);
      return text ? { ok: true, args: { text } } : { ok: false, error: "text is required." };
    }
    case "fill_contact_form": {
      const out = { name: str("name", 100), email: str("email", 200), subject: str("subject", 200), message: str("message", 4000) };
      if (!Object.values(out).some(Boolean)) return { ok: false, error: "Nothing to fill." };
      if (out.email && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(out.email)) return { ok: false, error: "That email address doesn't look valid." };
      return { ok: true, args: out };
    }
    case "remember": {
      const fact = str("fact", 300);
      return fact ? { ok: true, args: { fact } } : { ok: false, error: "fact is required." };
    }
    case "forget": {
      const match = str("match", 300);
      return match ? { ok: true, args: { match } } : { ok: false, error: "match is required." };
    }
    case "scroll_page": {
      const direction = oneOf("direction", ["up", "down", "top", "bottom"] as const);
      return direction ? { ok: true, args: { direction } } : { ok: false, error: "Unknown direction." };
    }
    case "set_voice": {
      const rate = num("rate");
      const language = str("language", 10);
      if (rate === undefined && !language) return { ok: false, error: "Nothing to change." };
      if (language && !["en-IN", "hi-IN", "en-US", "en-GB"].includes(language)) return { ok: false, error: "Unsupported language." };
      return { ok: true, args: { rate: rate === undefined ? undefined : Math.min(2, Math.max(0.5, rate)), language } };
    }
    case "set_conversation_mode": {
      const mode = oneOf("mode", ["push-to-talk", "continuous", "wake-word"] as const);
      return mode ? { ok: true, args: { mode } } : { ok: false, error: "Unknown mode." };
    }
    case "open_link": {
      const url = str("url", 2000);
      try {
        const u = new URL(url ?? "");
        if (u.protocol !== "https:") throw new Error();
        return { ok: true, args: { url: u.toString() } };
      } catch {
        return { ok: false, error: "Only https links can be opened." };
      }
    }
    default:
      return { ok: true, args: {} };
  }
}
