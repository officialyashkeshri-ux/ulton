import { PAGES, type PageId } from "./tools";
import { normalize } from "./text";

/** Knowledge base shown on /knowledge and searched by JARVIS ("search website content"). */
export interface Article {
  id: string;
  title: string;
  page: PageId;
  section?: string;
  body: string;
  keywords: string[];
}

export const ARTICLES: Article[] = [
  {
    id: "getting-started", title: "Getting started with JARVIS", page: "command", section: "voice",
    body: "Tap the core or the microphone button and speak, or type in the conversation panel. Say \"Hey Jarvis\" when continuous mode is on. JARVIS understands English, Hindi and Hinglish and answers out loud.",
    keywords: ["start", "begin", "how to use", "talk", "speak", "microphone", "help", "shuru"],
  },
  {
    id: "voice-commands", title: "Voice commands you can try", page: "command", section: "voice",
    body: "Ask anything (research, coding, writing, planning) or control the site: \"open settings\", \"switch to crimson theme\", \"start a 5 minute timer\", \"take a note: buy milk\", \"what is 18% of 2400\", \"search the site for privacy\", \"fill the mission brief\", \"what is on my screen\".",
    keywords: ["commands", "examples", "what can you do", "features", "list"],
  },
  {
    id: "continuous-mode", title: "Continuous conversation and the wake word", page: "settings", section: "behaviour",
    body: "In continuous mode JARVIS keeps listening while this tab is open and visible. With \"require wake word\" on, it only acts on sentences containing \"Jarvis\". Browsers stop the microphone when the tab is hidden or the phone screen locks, so there is no background listening on the web.",
    keywords: ["continuous", "wake word", "hey jarvis", "always listening", "hands free", "background"],
  },
  {
    id: "interrupt", title: "Interrupting JARVIS", page: "settings", section: "behaviour",
    body: "Tap the core, press Esc or say \"stop\" to cut JARVIS off. With voice interruption enabled, speaking over JARVIS stops it automatically; this works best with headphones because speakers can echo into the microphone.",
    keywords: ["interrupt", "stop", "barge in", "cancel", "quiet", "ruko"],
  },
  {
    id: "languages", title: "Hindi, English and Hinglish", page: "settings", section: "voice_settings",
    body: "Language mode Auto answers in the language you speak. Hindi uses the hi-IN recogniser and a Hindi voice for Devanagari text. Hinglish uses the en-IN recogniser and replies in Roman Hindi. Install a Hindi voice in your operating system for the best Hindi speech.",
    keywords: ["hindi", "hinglish", "english", "language", "bhasha", "हिंदी", "voice"],
  },
  {
    id: "vision", title: "Vision: screen sharing and images", page: "vision", section: "screen_share",
    body: "In the Vision Lab you can share a screen, window or tab, or upload an image, and ask JARVIS about it. The browser always asks for permission and shows a sharing indicator. Frames are only sent to Gemini when you ask a question; nothing is recorded or stored. Mobile browsers generally do not support screen sharing; use image upload instead.",
    keywords: ["screen", "share", "screenshot", "image", "photo", "upload", "vision", "camera", "see"],
  },
  {
    id: "privacy", title: "Privacy and security", page: "settings", section: "behaviour",
    body: "The Gemini API key stays on the server and is never sent to your browser. Conversations, memories and settings are stored only in this browser (localStorage) and are sent to Gemini only as part of your requests. Memories never store passwords, PINs, OTPs or card numbers. Forms are only filled after you confirm.",
    keywords: ["privacy", "security", "data", "api key", "storage", "safe", "delete"],
  },
  {
    id: "memory", title: "Memory Center", page: "memory", section: "memories",
    body: "Tell JARVIS \"remember that I prefer Python\" and it will use that in future answers. View, edit or delete memories and past conversations in the Memory Center, or turn memory off entirely.",
    keywords: ["memory", "remember", "forget", "history", "chats", "yaad"],
  },
  {
    id: "tools", title: "Built-in tools", page: "tools", section: "timer",
    body: "Tools include a countdown timer with an alarm sound, notes, an exact calculator and the Mission Brief form. JARVIS can operate all of them by voice.",
    keywords: ["timer", "notes", "calculator", "form", "tools", "alarm", "math"],
  },
  {
    id: "models", title: "Choosing a Gemini model", page: "settings", section: "model",
    body: "Pick the Gemini model in Settings. Flash models are fastest for voice conversations; Pro models reason more deeply but answer slower. Only models allowed by the server administrator are listed.",
    keywords: ["model", "gemini", "flash", "pro", "ai", "brain", "speed"],
  },
  {
    id: "browser-support", title: "Browser support and limitations", page: "settings", section: "browser_support",
    body: "Speech recognition uses the Web Speech API, available in Chrome, Edge and Samsung Internet (desktop and Android) and in Safari 14.1+. Firefox does not support it, so use text input there. Speech output works in all modern browsers. Screen sharing needs a desktop browser.",
    keywords: ["browser", "support", "chrome", "firefox", "safari", "android", "iphone", "not working", "microphone permission"],
  },
  {
    id: "themes", title: "Themes", page: "settings", section: "behaviour",
    body: "Three looks: Arc (blue and cyan), Crimson (red and gold armour) and Stealth (white and violet). Say \"switch to crimson theme\".",
    keywords: ["theme", "colour", "color", "red", "blue", "appearance", "look"],
  },
];

export interface SearchResult { title: string; snippet: string; page: PageId; section?: string; score: number }

export function searchSite(query: string, limit = 6): SearchResult[] {
  const q = normalize(query);
  const terms = q.split(" ").filter((t) => t.length > 1);
  if (!terms.length) return [];
  const docs: Omit<SearchResult, "score">[] & { text?: string }[] = [];
  const scored: SearchResult[] = [];
  const consider = (title: string, body: string, keywords: string[], page: PageId, section?: string) => {
    const t = normalize(title), b = normalize(body), k = normalize(keywords.join(" "));
    let score = 0;
    for (const term of terms) {
      if (t.includes(term)) score += 5;
      if (k.includes(term)) score += 3;
      if (b.includes(term)) score += 1;
    }
    if (t.includes(q)) score += 6;
    if (score > 0) scored.push({ title, snippet: body.slice(0, 160), page, section, score });
  };
  ARTICLES.forEach((a) => consider(a.title, a.body, a.keywords, a.page, a.section));
  (Object.keys(PAGES) as PageId[]).forEach((p) => consider(PAGES[p].title, `${PAGES[p].title} page`, [p], p));
  void docs;
  return scored.sort((a, b) => b.score - a.score).slice(0, limit);
}
