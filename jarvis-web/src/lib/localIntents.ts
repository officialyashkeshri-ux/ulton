import { normalize, wordRe } from "./text";
import { PAGES, type PageId, type ThemeId } from "./tools";

export interface LocalCall { name: string; args: Record<string, unknown> }

const PAGE_WORDS: [PageId, string][] = [
  ["settings", "settings|setting|सेटिंग|सेटिंग्स|preferences"],
  ["memory", "memory center|memory|memories|मेमोरी|याददाश्त"],
  ["activity", "activity monitor|activity|logs|गतिविधि"],
  ["vision", "vision lab|vision|screen share|विज़न"],
  ["tools", "tools|tool|टूल्स"],
  ["knowledge", "knowledge base|knowledge|docs|help center"],
  ["command", "command center|home|dashboard|होम|डैशबोर्ड"],
];
const OPEN = "open|go to|show|take me to|navigate to|switch to|kholo|khol do|dikhao|pe jao|par jao|खोलो|दिखाओ|पर जाओ";
const FILLER = "the|a|me|my|please|page|section|screen|now|jarvis|hey|to|ko|pe|par|zara|करो|को|पर|ज़रा";
const THEME_WORDS: [ThemeId, string][] = [
  ["crimson", "crimson|red|iron man|gold|लाल"],
  ["stealth", "stealth|white|violet|purple"],
  ["arc", "arc|blue|cyan|default|नीला"],
];

/**
 * Instant website commands that work even without the Gemini key or network:
 * navigation and theme changes. Everything else goes to Gemini.
 */
export function parseLocal(text: string): LocalCall | null {
  const t = normalize(text);
  if (!t || t.split(" ").length > 7) return null;

  if (wordRe("theme|mode|colour|color|थीम").test(t)) {
    for (const [theme, words] of THEME_WORDS) if (wordRe(words).test(t)) return { name: "set_theme", args: { theme } };
  }
  if (wordRe(OPEN).test(t) || t.split(" ").length <= 2) {
    for (const [page, words] of PAGE_WORDS) {
      if (!wordRe(words).test(t)) continue;
      // Only a pure "open X" phrase; "show me the docs about privacy" is a question for Gemini.
      const leftover = t
        .replace(new RegExp(wordRe(OPEN).source, "giu"), " ")
        .replace(new RegExp(wordRe(words).source, "giu"), " ")
        .replace(new RegExp(wordRe(FILLER).source, "giu"), " ")
        .trim();
      if (leftover && leftover.split(/\s+/).length > 1) return null;
      return { name: "navigate", args: { page } };
    }
  }
  return null;
}

export const pageTitle = (p: PageId) => PAGES[p].title;
