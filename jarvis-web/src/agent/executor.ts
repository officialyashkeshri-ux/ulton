"use client";

import { calculate } from "@/lib/calc";
import { searchSite } from "@/lib/siteIndex";
import { containsSecret, type LanguageMode } from "@/lib/text";
import { PAGES, SECTIONS, THEMES, TOOLS_ON_PAGE, TOOL_NAMES, type PageId, type ThemeId } from "@/lib/tools";
import { jarvis } from "@/state/store";
import { vision } from "./vision";

export interface ToolResult { ok: boolean; message: string; data?: Record<string, unknown> }
export interface Call { name: string; args: Record<string, unknown> }

/** Router hook-up (set by <AgentBridge/> because next/navigation hooks live in React). */
let navigateFn: ((path: string) => void) | null = null;
export const setNavigator = (fn: (path: string) => void) => { navigateFn = fn; };

const SECTION_PAGE: Record<string, PageId> = {
  conversation: "command", voice: "command", activity: "command", status: "command",
  history: "memory", memories: "memory",
  timer: "tools", notes: "tools", calculator: "tools", mission_form: "tools",
  screen_share: "vision", image_upload: "vision",
  model: "settings", voice_settings: "settings", behaviour: "settings", browser_support: "settings",
};

const wait = (ms: number) => new Promise((r) => setTimeout(r, ms));
async function until(check: () => boolean, timeout = 2500): Promise<boolean> {
  const start = Date.now();
  while (Date.now() - start < timeout) { if (check()) return true; await wait(50); }
  return check();
}
const str = (v: unknown) => (typeof v === "string" ? v.trim() : v == null ? "" : String(v));

async function goTo(page: PageId): Promise<boolean> {
  if (jarvis().page === page) return true;
  if (!navigateFn) return false;
  navigateFn(PAGES[page].path);
  return until(() => jarvis().page === page);
}

async function openSection(section: string): Promise<ToolResult> {
  const page = SECTION_PAGE[section];
  if (!page) return { ok: false, message: `There is no section called "${section}".` };
  if (!(await goTo(page))) return { ok: false, message: "Navigation failed." };
  const found = await until(() => !!document.querySelector(`[data-section="${section}"]`));
  const el = document.querySelector<HTMLElement>(`[data-section="${section}"]`);
  if (!found || !el) return { ok: false, message: `The ${section.replace("_", " ")} section isn't on screen.` };
  el.scrollIntoView({ behavior: "smooth", block: "center" });
  jarvis().set({ highlight: section });
  setTimeout(() => { if (jarvis().highlight === section) jarvis().set({ highlight: null }); }, 2600);
  return { ok: true, message: `Opened ${section.replace(/_/g, " ")}.`, data: { page } };
}

// ------------------------------------------------------------------ DOM reading and clicking
type Interactive = { label: string; kind: string; el: HTMLElement };

function labelOf(el: HTMLElement): string {
  return (el.getAttribute("aria-label") || el.getAttribute("title") || (el as HTMLInputElement).placeholder || el.innerText || "").replace(/\s+/g, " ").trim().slice(0, 80);
}

function visible(el: HTMLElement) {
  const r = el.getBoundingClientRect();
  const s = getComputedStyle(el);
  return r.width > 0 && r.height > 0 && s.visibility !== "hidden" && s.display !== "none";
}

function interactives(): Interactive[] {
  const nodes = Array.from(document.querySelectorAll<HTMLElement>("main button, main a[href], main input, main select, main textarea, nav a[href], [role=dialog] button"));
  return nodes
    .filter((el) => visible(el) && !(el as HTMLButtonElement).disabled && (el as HTMLInputElement).type !== "password")
    .map((el) => ({ el, label: labelOf(el), kind: el.tagName === "A" ? "link" : el.tagName === "BUTTON" ? "button" : "field" }))
    .filter((x) => x.label);
}

export function readPage() {
  const main = document.querySelector("main");
  const headings = Array.from(main?.querySelectorAll("h1,h2,h3") ?? []).map((h) => (h as HTMLElement).innerText.trim()).filter(Boolean).slice(0, 20);
  const text = (main?.innerText ?? "").replace(/\n{2,}/g, "\n").slice(0, 3500);
  const elements = interactives().slice(0, 60).map(({ label, kind }) => ({ label, kind }));
  return { page: PAGES[jarvis().page].title, headings, text, elements };
}

function findElement(label: string): Interactive | null {
  const want = label.toLowerCase().trim();
  const all = interactives();
  return all.find((x) => x.label.toLowerCase() === want)
    ?? all.find((x) => x.label.toLowerCase().startsWith(want))
    ?? all.find((x) => x.label.toLowerCase().includes(want))
    ?? null;
}

const DANGER = /delete|clear|reset|remove|erase|wipe|submit|send|forget all/i;

// ------------------------------------------------------------------ confirmation policy
/** Returns a confirmation question when a call needs the user's explicit "yes", else null. */
export function confirmationFor(call: Call): { title: string; prompt: string; detail?: string } | null {
  if (call.name === "fill_form") {
    const a = call.args;
    const fields = ["name", "email", "subject", "priority", "message"].filter((k) => str(a[k])).map((k) => `${k}: ${str(a[k]).slice(0, 120)}`).join("\n");
    return {
      title: a.submit ? "Fill and submit the Mission Brief?" : "Fill the Mission Brief form?",
      prompt: a.submit ? "Shall I fill in and submit the Mission Brief with these details? Say yes or no." : "Shall I fill in the Mission Brief form with these details? Say yes or no.",
      detail: fields || "(no fields)",
    };
  }
  if (call.name === "click_element") {
    const target = findElement(str(call.args.label));
    const label = target?.label ?? str(call.args.label);
    if (DANGER.test(label) || target?.el.dataset.danger === "true") {
      return { title: `Click "${label}"?`, prompt: `"${label}" may delete or send something. Should I click it? Say yes or no.` };
    }
  }
  return null;
}

// ------------------------------------------------------------------ execution
export async function execute(call: Call, ctx: { language: LanguageMode }): Promise<ToolResult> {
  if (!TOOL_NAMES.has(call.name)) return { ok: false, message: `Unknown action "${call.name}". I can only use my built-in website functions.` };
  const a = call.args ?? {};
  const s = jarvis();
  switch (call.name) {
    case "navigate": {
      const page = str(a.page) as PageId;
      if (!(page in PAGES)) return { ok: false, message: `There is no page called "${page}".` };
      const ok = await goTo(page);
      return ok ? { ok: true, message: `Opened ${PAGES[page].title}.`, data: { path: PAGES[page].path } } : { ok: false, message: "Navigation didn't complete." };
    }
    case "open_section": {
      const section = str(a.section);
      if (!(SECTIONS as readonly string[]).includes(section)) return { ok: false, message: `Unknown section "${section}".` };
      return openSection(section);
    }
    case "open_tool": {
      const tool = str(a.tool);
      if (!(TOOLS_ON_PAGE as readonly string[]).includes(tool)) return { ok: false, message: `Unknown tool "${tool}".` };
      return openSection(tool);
    }
    case "set_theme": {
      const theme = str(a.theme) as ThemeId;
      if (!(THEMES as readonly string[]).includes(theme)) return { ok: false, message: `Unknown theme "${theme}". Options: ${THEMES.join(", ")}.` };
      s.setSettings({ theme });
      const ok = await until(() => document.documentElement.dataset.theme === theme, 1000);
      return { ok, message: ok ? `Theme switched to ${theme}.` : "The theme didn't apply." };
    }
    case "search_site": {
      const query = str(a.query);
      const results = searchSite(query);
      s.set({ search: { query, results } });
      return {
        ok: true,
        message: results.length ? `Found ${results.length} result${results.length > 1 ? "s" : ""} for "${query}".` : `Nothing on the site matches "${query}".`,
        data: { results: results.map((r) => ({ title: r.title, page: r.page, snippet: r.snippet })) },
      };
    }
    case "start_timer": {
      const secs = Math.round(Number(a.seconds));
      if (!Number.isFinite(secs) || secs < 1 || secs > 86400) return { ok: false, message: "Timers can run from 1 second to 24 hours." };
      const label = str(a.label) || "Timer";
      s.startTimer(secs, label);
      return { ok: true, message: `${label} started for ${formatDuration(secs)}. It will ring while this page is open.`, data: { endsAt: new Date(Date.now() + secs * 1000).toLocaleTimeString() } };
    }
    case "add_note": {
      const text = str(a.text);
      if (!text) return { ok: false, message: "The note was empty." };
      s.addNote(text);
      return { ok: true, message: "Note saved.", data: { notes: jarvis().notes.length } };
    }
    case "calculate": {
      try {
        const v = calculate(str(a.expression));
        return { ok: true, message: `${str(a.expression)} = ${v}`, data: { result: v } };
      } catch (e) {
        return { ok: false, message: `I couldn't calculate that: ${(e as Error).message}.` };
      }
    }
    case "fill_form": {
      if (!(await goTo("tools"))) return { ok: false, message: "Couldn't open the Tools page." };
      const d = { ...s.formDraft };
      for (const k of ["name", "email", "subject", "message"] as const) if (str(a[k])) d[k] = str(a[k]).slice(0, 2000);
      if (["low", "normal", "high", "critical"].includes(str(a.priority))) d.priority = str(a.priority);
      jarvis().set({ formDraft: d });
      await openSection("mission_form");
      // STEP: verify the DOM now shows the values.
      const filled = await until(() => (document.querySelector<HTMLInputElement>("#mission-subject")?.value ?? "") === d.subject, 1500);
      if (a.submit) {
        const m = jarvis().submitMission();
        if (!m) return { ok: false, message: "The form was filled, but it can't be submitted until name, subject and message are filled in." };
        return { ok: true, message: `Mission Brief "${m.subject}" submitted.`, data: { missions: jarvis().missions.length } };
      }
      return { ok: filled, message: filled ? "The Mission Brief is filled in. Review it and press Submit, or ask me to submit it." : "I couldn't verify the form was filled." };
    }
    case "read_page":
      return { ok: true, message: `Read the ${PAGES[s.page].title} page.`, data: readPage() };
    case "click_element": {
      const target = findElement(str(a.label));
      if (!target) return { ok: false, message: `There's no button or link called "${str(a.label)}" on this page.`, data: { available: interactives().slice(0, 25).map((x) => x.label) } };
      target.el.scrollIntoView({ block: "center" });
      target.el.focus();
      target.el.click();
      return { ok: true, message: `Clicked "${target.label}".` };
    }
    case "analyze_screen": {
      const img = await vision.capture();
      if (!img) return { ok: false, message: "Nothing is shared yet. Open the Vision Lab and start screen sharing or upload an image, then ask again." };
      const started = performance.now();
      const res = await fetch("/api/vision", {
        method: "POST",
        headers: { "content-type": "application/json", ...(s.settings.accessCode ? { "x-jarvis-access": s.settings.accessCode } : {}) },
        body: JSON.stringify({ image: img, question: str(a.question) || "What is on this screen?", language: ctx.language, model: s.settings.model || undefined }),
      });
      const json = await res.json().catch(() => ({}));
      if (!res.ok) return { ok: false, message: json?.error?.message ?? "Vision analysis failed." };
      s.log({ kind: "vision", title: `Analysed ${vision.kind === "screen" ? "shared screen" : "image"}`, ok: true, ms: Math.round(performance.now() - started) });
      return { ok: true, message: "Analysed the image.", data: { answer: json.answer, source: vision.kind } };
    }
    case "remember": {
      if (!s.settings.memoryEnabled) return { ok: false, message: "Memory is turned off in the Memory Center." };
      const key = str(a.key), value = str(a.value);
      if (!key || !value) return { ok: false, message: "I need both what to remember and its value." };
      if (containsSecret(`${key} ${value}`)) return { ok: false, message: "For your safety I never store passwords, PINs, OTPs or card numbers." };
      s.remember(key, value);
      return { ok: true, message: `I'll remember that ${key} is ${value}.` };
    }
    case "forget": {
      const n = s.forget(str(a.key));
      return n ? { ok: true, message: `Forgot ${n} memor${n > 1 ? "ies" : "y"}.` } : { ok: false, message: `I don't have a memory about "${str(a.key)}".` };
    }
    case "set_voice": {
      const patch: Record<string, unknown> = {};
      if (a.rate !== undefined) {
        const r = Number(a.rate);
        if (!Number.isFinite(r)) return { ok: false, message: "Speed must be a number." };
        patch.rate = Math.min(2, Math.max(0.5, r));
      }
      if (["auto", "en", "hi", "hinglish"].includes(str(a.language))) patch.language = str(a.language);
      if (typeof a.continuous === "boolean") patch.continuous = a.continuous;
      if (!Object.keys(patch).length) return { ok: false, message: "No voice setting was given." };
      s.setSettings(patch);
      return { ok: true, message: "Voice settings updated.", data: patch };
    }
    case "new_chat":
      s.newChat();
      return { ok: true, message: "Started a new conversation." };
  }
  return { ok: false, message: "Not implemented." };
}

export function formatDuration(sec: number): string {
  const h = Math.floor(sec / 3600), m = Math.floor((sec % 3600) / 60), s = sec % 60;
  return [h && `${h} hour${h > 1 ? "s" : ""}`, m && `${m} minute${m > 1 ? "s" : ""}`, s && `${s} second${s > 1 ? "s" : ""}`].filter(Boolean).join(" ") || "0 seconds";
}
