export type LanguageMode = "auto" | "en" | "hi" | "hinglish";
export type ResolvedLanguage = "en" | "hi" | "hinglish";

export const hasDevanagari = (s: string) => /[ऀ-ॿ]/.test(s);

/** Lower-case, strip punctuation (keeps Devanagari letters and marks), collapse spaces. */
export function normalize(s: string): string {
  return s
    .toLowerCase()
    .replace(/[’']/g, "")
    .replace(/[.,!?;:"“”()[\]{}<>|/\\।॥…—–-]+/g, " ")
    .replace(/\s+/g, " ")
    .trim();
}

/** Word boundary that also works with Devanagari vowel signs (JS \b is ASCII-only). */
export function wordRe(alternatives: string, flags = "iu"): RegExp {
  return new RegExp(`(?<![\\p{L}\\p{M}\\p{N}])(?:${alternatives})(?![\\p{L}\\p{M}\\p{N}])`, flags);
}

const HINGLISH = new Set(
  "kya kaise kaisa hai hain ho mujhe mera meri mere tum aap karo kar kardo batao bata dikhao kholo khol chalao lagao yaad rakhna nahi haan aur bhi ko ka ki ke se mein pe par abhi jaldi thoda zara bolo samjhao kaun kahan kyun kab".split(" "),
);

export function resolveLanguage(mode: LanguageMode, text: string): ResolvedLanguage {
  if (mode !== "auto") return mode;
  if (hasDevanagari(text)) return "hi";
  const words = normalize(text).split(" ");
  const hits = words.filter((w) => HINGLISH.has(w)).length;
  return hits >= 2 || (hits >= 1 && words.length <= 4) ? "hinglish" : "en";
}

/** Speech recognition locale for a language mode. */
export const recognitionLocale = (mode: LanguageMode) => (mode === "hi" ? "hi-IN" : "en-IN");

// ------------------------------------------------------------------ streaming speech
/** Releases complete sentences from streamed text so speech can start before the reply ends. */
export class SentenceChunker {
  private buf = "";
  constructor(private softLimit = 220) {}

  push(delta: string): string[] {
    this.buf += delta;
    const out: string[] = [];
    const re = /[.!?।](?=\s)|\n/;
    for (;;) {
      const m = re.exec(this.buf);
      if (!m) break;
      const end = m.index + m[0].length;
      const s = cleanForSpeech(this.buf.slice(0, end));
      this.buf = this.buf.slice(end);
      if (s) out.push(s);
    }
    if (this.buf.length > this.softLimit) {
      let cut = Math.max(this.buf.lastIndexOf(","), this.buf.lastIndexOf(";"));
      if (cut < 40) cut = this.buf.lastIndexOf(" ");
      if (cut > 0) {
        const s = cleanForSpeech(this.buf.slice(0, cut + 1));
        this.buf = this.buf.slice(cut + 1);
        if (s) out.push(s);
      }
    }
    return out;
  }

  flush(): string | null {
    const s = cleanForSpeech(this.buf);
    this.buf = "";
    return s || null;
  }
}

/** Strips markdown so it is not read aloud. */
export function cleanForSpeech(s: string): string {
  return s
    .replace(/```[\s\S]*?```/g, " code block ")
    .replace(/`([^`]*)`/g, "$1")
    .replace(/\[([^\]]+)]\([^)]+\)/g, "$1")
    .replace(/^\s*#{1,6}\s*/gm, "")
    .replace(/^\s*[-*•]\s+/gm, "")
    .replace(/[*_~]{1,3}/g, "")
    .replace(/https?:\/\/\S+/g, "link")
    .replace(/\s+/g, " ")
    .trim();
}

// ------------------------------------------------------------------ confirmations
export type Answer = "yes" | "no" | "unknown";
const NO = ["no", "nope", "nah", "cancel", "stop", "dont", "do not", "never mind", "abort", "nahi", "nahin", "nai", "mat", "rehne do", "ruko", "नहीं", "नही", "मत", "रहने दो", "रुको", "रद्द"];
const YES = ["yes", "yeah", "yep", "yup", "sure", "ok", "okay", "confirm", "confirmed", "do it", "go ahead", "please do", "correct", "affirmative", "submit", "haan", "han", "haa", "ha", "ji", "haan ji", "bilkul", "theek hai", "thik hai", "kar do", "karo", "हाँ", "हां", "जी", "ठीक है", "कर दो", "बिल्कुल"];

export function parseAnswer(text: string): Answer {
  const t = ` ${normalize(text)} `;
  if (NO.some((w) => t.includes(` ${w} `))) return "no";
  if (YES.some((w) => t.includes(` ${w} `))) return "yes";
  return "unknown";
}

// ------------------------------------------------------------------ privacy
const SECRET = wordRe("password|passcode|pin|otp|one time|verification code|cvv|cvc|secret|security code|2fa|upi pin|पासवर्ड|ओटीपी|पिन");
const CARD = /\b(?:\d[ -]?){13,19}\b/;
const CODE_CTX = wordRe("code|otp|pin|कोड");

export function containsSecret(text: string): boolean {
  return SECRET.test(text) || CARD.test(text) || (CODE_CTX.test(text) && /\b\d{4,8}\b/.test(text));
}

// ------------------------------------------------------------------ wake word
const WAKE = /(?:^|\s)(?:(?:hey|hi|ok|okay|hello|हे|ओके|हाय)\s+)?(jarvis|jervis|jarvas|javis|jarwis|जार्विस|जारविस)(?=\s|$)/u;

/** Null when no wake word; otherwise the command spoken after "Hey Jarvis" (may be empty). */
export function detectWake(text: string): string | null {
  const t = normalize(text);
  const m = WAKE.exec(t);
  if (!m) return null;
  return t.slice(m.index + m[0].length).trim();
}

const STOP = new Set(["stop", "stop it", "stop talking", "be quiet", "quiet", "shut up", "enough", "cancel", "bas", "bas karo", "chup", "ruko", "रुको", "बस", "चुप", "jarvis stop", "stop jarvis"]);
export const isStopCommand = (text: string) => STOP.has(normalize(text));
