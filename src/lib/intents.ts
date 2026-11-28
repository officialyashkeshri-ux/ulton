// Fast, offline intents handled without Gemini (instant response, works with no API key).
import type { PageId } from "./tools";

export type LocalIntent =
  | { kind: "wake" }
  | { kind: "stop" }
  | { kind: "navigate"; page: PageId }
  | { kind: "time" };

// Unicode-aware word boundary (JS \b is ASCII-only and fails next to Devanagari).
const W = "[\\p{L}\\p{M}\\p{N}_]";
const re = (src: string, flags = "iu") => new RegExp(src.replace(/\\b/g, `(?:(?<!${W})(?=${W})|(?<=${W})(?!${W}))`), flags);

const WAKE = re("^\\s*(hey|hi|ok|okay|hello|he|ae|हे|हाय|ओके)?\\s*(jarvis|jarvas|jervis|javis|जार्विस|जारविस)\\b[\\s,.!?]*");

/** Strips a leading "Hey Jarvis". Returns null when the wake phrase is absent. */
export function stripWake(text: string): string | null {
  const m = WAKE.exec(text);
  return m ? text.slice(m[0].length).trim() : null;
}

const PAGE_WORDS: [RegExp, PageId][] = [
  [re("\\b(home|dashboard|core|main screen|होम)\\b"), "home"],
  [re("\\b(chat|conversation|बातचीत)\\b"), "chat"],
  [re("\\b(commands?|command center|activity( monitor)?|help)\\b"), "commands"],
  [re("\\b(vision|screen assistant|screen share|image analysis)\\b"), "vision"],
  [re("\\b(memory|memories|memory center|याद)\\b"), "memory"],
  [re("\\b(tools?|timer|calculator|notes|converter)\\b"), "tools"],
  [re("\\b(contact|contact form|संपर्क)\\b"), "contact"],
  [re("\\b(settings?|सेटिंग्स?)\\b"), "settings"],
];

const NAV_VERB = re("^(open|go to|goto|show( me)?|take me to|navigate to|switch to|jao|chalo)\\b|\\b(kholo|khol do|dikhao|pe jao|par jao|पर जाओ|खोलो|दिखाओ)$");
const STOP = re("^(stop|stop it|stop talking|cancel|ruko|ruk jao|bas|chup|shut up|बस|रुको|चुप)[\\s.!]*$");
const TIME = re("\\b(what time|time kya|kitne baje|टाइम क्या|कितने बजे|current time)\\b");

export function parseLocalIntent(raw: string): LocalIntent | null {
  const t = raw.trim().toLowerCase().replace(/[.!?]+$/, "");
  const afterWake = stripWake(t);
  if (afterWake !== null && afterWake.length === 0) return { kind: "wake" };
  const s = (afterWake ?? t).trim();
  if (!s) return null;
  if (STOP.test(s)) return { kind: "stop" };
  if (TIME.test(s)) return { kind: "time" };
  // Navigation only for short, clearly navigational phrases; anything richer goes to Gemini.
  if (NAV_VERB.test(s) && s.split(/\s+/).length <= 6) {
    const stripped = s.replace(/\b(page|screen|section|the|par|pe|ko)\b/g, " ");
    for (const [rx, page] of PAGE_WORDS) if (rx.test(stripped)) return { kind: "navigate", page };
  }
  return null;
}
