// Searchable content of the website (pages, sections and help), used by search_site.
import type { PageId, SectionId } from "./tools";

export interface IndexEntry {
  page: PageId;
  section?: SectionId;
  title: string;
  text: string;
}

export const SITE_INDEX: IndexEntry[] = [
  { page: "home", title: "Core dashboard", text: "Main JARVIS interface with the animated AI core, live waveform, transcript, microphone, stop button and system status." },
  { page: "home", section: "status", title: "System status", text: "Microphone permission, speech recognition support, speech voices, Gemini connection, network and screen sharing indicators." },
  { page: "chat", section: "conversation", title: "AI conversation", text: "Full chat with JARVIS. Type or speak, see streamed answers, tool actions and copy replies." },
  { page: "chat", section: "history", title: "Chat history", text: "Previous conversations saved in this browser. Clear history or start a new chat." },
  { page: "commands", section: "command-center", title: "Voice command center", text: "Examples of voice commands in English, Hindi and Hinglish: navigation, themes, timers, calculator, notes, forms, screen questions." },
  { page: "commands", section: "activity", title: "AI activity monitor", text: "Live log of listening, thinking, tool calls, response times and token usage." },
  { page: "commands", section: "help", title: "Help and browser limits", text: "Speech recognition works in Chrome and Edge. Safari and Firefox have limited support. Background listening stops when the tab is hidden. Screen sharing needs a desktop browser." },
  { page: "vision", section: "screen-share", title: "Screen assistant", text: "Share your screen or a tab so JARVIS can explain what is visible, read text and help you find buttons. Snapshot this website without sharing." },
  { page: "vision", section: "image-upload", title: "Image analysis", text: "Upload or drop an image and ask JARVIS questions about it." },
  { page: "memory", section: "memories", title: "Memory center", text: "Things JARVIS remembers: view, add, edit, delete, disable memory. Passwords, OTPs and card numbers are never stored." },
  { page: "tools", section: "timer", title: "Timer", text: "Countdown timer with alarm sound. Say set a timer for five minutes." },
  { page: "tools", section: "calculator", title: "Calculator", text: "Exact calculator for arithmetic, percentages, powers, square roots and trigonometry." },
  { page: "tools", section: "notes", title: "Notes", text: "Quick notes saved in your browser. Say take a note." },
  { page: "tools", section: "converter", title: "Unit converter", text: "Convert length, weight, temperature, data size and time units." },
  { page: "contact", section: "contact-form", title: "Contact form", text: "Send a message: name, email, subject and message. JARVIS can fill and submit it after you confirm." },
  { page: "settings", section: "voice", title: "Voice settings", text: "Choose voice, speaking speed, pitch, recognition language, conversation mode, wake word and voice interruption." },
  { page: "settings", section: "model", title: "Model selection", text: "Choose the Gemini model: 2.5 Flash, 2.5 Flash Lite, 2.5 Pro or 2.0 Flash. Change theme accent and particles." },
];

const tokenize = (s: string) => s.toLowerCase().normalize("NFKD").replace(/[^\p{L}\p{N}\s]/gu, " ").split(/\s+/).filter((w) => w.length > 1);

export function searchSite(query: string, limit = 5) {
  const q = tokenize(query);
  if (!q.length) return [];
  return SITE_INDEX.map((e) => {
    const title = tokenize(e.title);
    const body = tokenize(e.text);
    let score = 0;
    for (const w of q) {
      if (title.some((t) => t.startsWith(w))) score += 3;
      if (body.some((t) => t.startsWith(w))) score += 1;
    }
    return { entry: e, score };
  })
    .filter((r) => r.score > 0)
    .sort((a, b) => b.score - a.score)
    .slice(0, limit)
    .map((r) => r.entry);
}
