/**
 * The complete set of actions JARVIS can take on this website. The server declares these to
 * Gemini; the browser executes them. Gemini can only *request* one of these named, typed
 * operations: there is no "run code" or "fetch arbitrary URL" tool.
 */
export type ParamType = "string" | "integer" | "number" | "boolean" | "object";

export interface ToolParam {
  type: ParamType;
  description: string;
  enum?: string[];
  properties?: Record<string, ToolParam>;
}

export interface ToolSpec {
  name: string;
  description: string;
  params?: Record<string, ToolParam>;
  required?: string[];
  /** Requires an explicit "yes" from the user before it runs. */
  confirm?: boolean;
}

export const PAGES = {
  command: { path: "/", title: "Command Center" },
  memory: { path: "/memory", title: "Memory Center" },
  activity: { path: "/activity", title: "Activity Monitor" },
  vision: { path: "/vision", title: "Vision Lab" },
  tools: { path: "/tools", title: "Tools" },
  knowledge: { path: "/knowledge", title: "Knowledge Base" },
  settings: { path: "/settings", title: "Settings" },
} as const;
export type PageId = keyof typeof PAGES;

export const SECTIONS = ["conversation", "voice", "activity", "status", "history", "timer", "notes", "calculator", "mission_form", "screen_share", "image_upload", "model", "voice_settings", "behaviour", "browser_support", "memories"] as const;
export const THEMES = ["arc", "crimson", "stealth"] as const;
export type ThemeId = (typeof THEMES)[number];
export const TOOLS_ON_PAGE = ["timer", "notes", "calculator", "mission_form"] as const;

export const TOOL_SPECS: ToolSpec[] = [
  {
    name: "navigate",
    description: "Go to a page of the JARVIS website.",
    params: { page: { type: "string", description: "Page to open", enum: Object.keys(PAGES) } },
    required: ["page"],
  },
  {
    name: "open_section",
    description: "Scroll to and highlight a section/panel on the website, switching page if needed.",
    params: { section: { type: "string", description: "Section to open", enum: [...SECTIONS] } },
    required: ["section"],
  },
  {
    name: "set_theme",
    description: "Change the website colour theme. arc = blue/cyan (default), crimson = red/gold armour, stealth = white/violet.",
    params: { theme: { type: "string", description: "Theme", enum: [...THEMES] } },
    required: ["theme"],
  },
  {
    name: "search_site",
    description: "Search the website's pages and knowledge base articles and show the results.",
    params: { query: { type: "string", description: "Search terms" } },
    required: ["query"],
  },
  {
    name: "open_tool",
    description: "Open one of the built-in tools.",
    params: { tool: { type: "string", description: "Tool", enum: [...TOOLS_ON_PAGE] } },
    required: ["tool"],
  },
  {
    name: "start_timer",
    description: "Start a countdown timer in the Tools page. It rings and JARVIS announces it while the page is open.",
    params: {
      seconds: { type: "integer", description: "Duration in seconds (1 to 86400)" },
      label: { type: "string", description: "Optional label" },
    },
    required: ["seconds"],
  },
  {
    name: "add_note",
    description: "Save a note in the Notes tool.",
    params: { text: { type: "string", description: "Note text" } },
    required: ["text"],
  },
  {
    name: "calculate",
    description: "Evaluate an arithmetic expression exactly (+ - * / ^ % parentheses, sqrt, sin, cos, tan, log, ln, pi, e).",
    params: { expression: { type: "string", description: "Expression, e.g. (12.5*4)^2/3" } },
    required: ["expression"],
  },
  {
    name: "fill_form",
    description: "Fill the Mission Brief form on the Tools page. The user is always asked to confirm first. Submitting is a separate confirmed step.",
    params: {
      name: { type: "string", description: "Name" },
      email: { type: "string", description: "Email" },
      subject: { type: "string", description: "Subject" },
      priority: { type: "string", description: "Priority", enum: ["low", "normal", "high", "critical"] },
      message: { type: "string", description: "Message body" },
      submit: { type: "boolean", description: "Also submit the form after filling" },
    },
    confirm: true,
  },
  {
    name: "read_page",
    description: "Read the visible text and the buttons/links/fields on the page the user is looking at on this website.",
  },
  {
    name: "click_element",
    description: "Click a button or link on the current page of this website by its visible label.",
    params: { label: { type: "string", description: "Visible text or accessible label" } },
    required: ["label"],
  },
  {
    name: "analyze_screen",
    description: "Look at the user's shared screen (or uploaded image) and answer a question about it. Only works after the user starts screen sharing or uploads an image in the Vision Lab.",
    params: { question: { type: "string", description: "What to look for or explain" } },
    required: ["question"],
  },
  {
    name: "remember",
    description: "Save a preference or fact the user explicitly asks JARVIS to remember. Never store passwords, OTPs, PINs or card numbers.",
    params: {
      key: { type: "string", description: "Short name, e.g. 'favourite language'" },
      value: { type: "string", description: "What to remember" },
    },
    required: ["key", "value"],
  },
  {
    name: "forget",
    description: "Delete a saved memory when the user asks.",
    params: { key: { type: "string", description: "Memory name" } },
    required: ["key"],
  },
  {
    name: "set_voice",
    description: "Change JARVIS's voice settings: speaking speed, conversation language or continuous listening.",
    params: {
      rate: { type: "number", description: "Speaking speed 0.5 to 2 (1 = normal)" },
      language: { type: "string", description: "Language mode", enum: ["auto", "en", "hi", "hinglish"] },
      continuous: { type: "boolean", description: "Continuous conversation mode" },
    },
  },
  {
    name: "new_chat",
    description: "Start a fresh conversation (the current one stays in chat history).",
  },
];

export const TOOL_NAMES = new Set(TOOL_SPECS.map((t) => t.name));
export const toolSpec = (name: string) => TOOL_SPECS.find((t) => t.name === name);

/** Converts a spec to a Gemini functionDeclaration (OpenAPI subset). */
export function toGeminiDeclaration(t: ToolSpec) {
  const conv = (p: ToolParam): Record<string, unknown> => ({
    type: p.type,
    description: p.description,
    ...(p.enum ? { enum: p.enum } : {}),
    ...(p.properties ? { properties: Object.fromEntries(Object.entries(p.properties).map(([k, v]) => [k, conv(v)])) } : {}),
  });
  return {
    name: t.name,
    description: t.description,
    ...(t.params && Object.keys(t.params).length
      ? {
          parameters: {
            type: "object",
            properties: Object.fromEntries(Object.entries(t.params).map(([k, v]) => [k, conv(v)])),
            ...(t.required?.length ? { required: t.required } : {}),
          },
        }
      : {}),
  };
}
