"use client";

import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from "react";
import { usePathname, useRouter } from "next/navigation";
import type { Content, Part, StreamEvent } from "@/lib/types";
import { ACCENTS, CONFIRM_TOOLS, PAGE_PATHS, SECTIONS, validateToolCall, type Accent, type PageId, type SectionId } from "@/lib/tools";
import { parseLocalIntent, stripWake } from "@/lib/intents";
import { calculate } from "@/lib/calc";
import { convert, resolveUnit, unitLabel } from "@/lib/units";
import { searchSite, type IndexEntry } from "@/lib/siteIndex";
import { isSensitive, redact } from "@/lib/privacy";
import { load, loadArray, save, uid } from "./storage";
import { getRecognitionCtor, isAndroid, isNo, isYes, Speaker, SpeechListener } from "./voice";
import { beep, frameFromStream, MicAnalyser, snapshotPage, startScreenShare } from "./media";
import { ChatError, fetchStatus, streamChat } from "./client";

// ---------------- types ----------------
export type Status = "idle" | "listening" | "thinking" | "speaking" | "executing";
export type Mode = "push-to-talk" | "continuous" | "wake-word";

export interface Settings {
  lang: string;
  voiceURI: string;
  rate: number;
  pitch: number;
  mode: Mode;
  bargeIn: boolean;
  micVisualizer: boolean;
  speakReplies: boolean;
  model: string;
  accent: Accent;
  particles: "off" | "low" | "high";
  memoryEnabled: boolean;
  historyEnabled: boolean;
}

export const DEFAULT_SETTINGS: Settings = {
  lang: "en-IN",
  voiceURI: "",
  rate: 1,
  pitch: 1,
  mode: "push-to-talk",
  bargeIn: true,
  micVisualizer: true,
  speakReplies: true,
  model: "gemini-2.5-flash",
  accent: "cyan",
  particles: "high",
  memoryEnabled: true,
  historyEnabled: true,
};

export interface ChatMessage {
  id: string;
  role: "user" | "jarvis" | "action" | "system";
  text: string;
  ok?: boolean;
  image?: string; // data URL thumbnail
  ts: number;
}
export interface Activity { id: string; ts: number; kind: string; detail: string; ms?: number; ok?: boolean }
export interface Memory { id: string; text: string; ts: number }
export interface Note { id: string; text: string; ts: number }
export interface Timer { id: string; label: string; total: number; endsAt: number; done: boolean }
export interface ContactForm { name: string; email: string; subject: string; message: string }
export interface Submission extends ContactForm { id: string; ts: number }
export interface Session { id: string; title: string; ts: number; messages: ChatMessage[]; contents: Content[] }
export interface Pending { id: string; prompt: string; resolve: (ok: boolean) => void; action?: () => void }

const EMPTY_FORM: ContactForm = { name: "", email: "", subject: "", message: "" };
const MAX_STEPS = 6;
const MAX_CONTENTS = 40;

const ACCENT_RGB: Record<Accent, [string, string]> = {
  cyan: ["0 229 255", "41 121 255"],
  blue: ["64 156 255", "0 229 255"],
  crimson: ["255 45 85", "255 140 60"],
  gold: ["255 196 0", "255 120 0"],
  emerald: ["0 230 140", "0 200 255"],
  violet: ["170 110 255", "0 210 255"],
};

// ---------------- context ----------------
interface JarvisApi {
  status: Status;
  settings: Settings;
  updateSettings: (p: Partial<Settings>) => void;
  messages: ChatMessage[];
  partial: string;
  streaming: string;
  activity: Activity[];
  memories: Memory[];
  addMemory: (t: string) => boolean;
  updateMemory: (id: string, t: string) => boolean;
  deleteMemory: (id: string) => void;
  clearMemories: () => void;
  notes: Note[];
  addNote: (t: string) => void;
  deleteNote: (id: string) => void;
  timers: Timer[];
  addTimer: (seconds: number, label?: string) => void;
  cancelTimer: (id: string) => void;
  calcHistory: { expr: string; result: string }[];
  pushCalc: (expr: string, result: string) => void;
  form: ContactForm;
  setForm: (f: Partial<ContactForm>) => void;
  submissions: Submission[];
  submitForm: () => { ok: boolean; message: string };
  sessions: Session[];
  newChat: () => void;
  openSession: (id: string) => void;
  deleteSession: (id: string) => void;
  clearHistory: () => void;
  pending: Pending | null;
  answerPending: (yes: boolean) => void;
  searchResults: { query: string; results: IndexEntry[] } | null;
  closeSearch: () => void;
  focusSection: string | null;
  apiStatus: { geminiConfigured: boolean; defaultModel: string; models: string[] } | null;
  micPermission: string;
  sttSupported: boolean;
  voices: SpeechSynthesisVoice[];
  screenStream: MediaStream | null;
  levelRef: React.MutableRefObject<number>;
  bandsRef: React.MutableRefObject<number[]>;
  // actions
  toggleMic: () => void;
  stopAll: () => void;
  emergencyStop: () => void;
  sendText: (text: string, opts?: { speak?: boolean; image?: string }) => void;
  shareScreen: () => Promise<boolean>;
  stopScreen: () => void;
  analyzeImage: (base64: string, question: string, source: string) => Promise<string>;
  testVoice: (text?: string) => void;
}

const Ctx = createContext<JarvisApi | null>(null);
export const useJarvis = () => {
  const v = useContext(Ctx);
  if (!v) throw new Error("useJarvis must be used inside JarvisProvider");
  return v;
};

const PAGE_LABEL: Record<PageId, string> = {
  home: "the core dashboard", chat: "the conversation", commands: "the command center", vision: "the screen assistant",
  memory: "the memory center", tools: "the tools", contact: "the contact page", settings: "settings",
};

// ---------------- provider ----------------
export function JarvisProvider({ children }: { children: ReactNode }) {
  const router = useRouter();
  const pathname = usePathname();

  const [hydrated, setHydrated] = useState(false);
  const [settings, setSettings] = useState<Settings>(DEFAULT_SETTINGS);
  const [status, setStatusState] = useState<Status>("idle");
  const [messages, setMessages] = useState<ChatMessage[]>([]);
  const [partial, setPartial] = useState("");
  const [streaming, setStreaming] = useState("");
  const [activity, setActivity] = useState<Activity[]>([]);
  const [memories, setMemories] = useState<Memory[]>([]);
  const [notes, setNotes] = useState<Note[]>([]);
  const [timers, setTimers] = useState<Timer[]>([]);
  const [calcHistory, setCalcHistory] = useState<{ expr: string; result: string }[]>([]);
  const [form, setFormState] = useState<ContactForm>(EMPTY_FORM);
  const [submissions, setSubmissions] = useState<Submission[]>([]);
  const [sessions, setSessions] = useState<Session[]>([]);
  const [pending, setPending] = useState<Pending | null>(null);
  const [searchResults, setSearchResults] = useState<{ query: string; results: IndexEntry[] } | null>(null);
  const [focusSection, setFocusSection] = useState<string | null>(null);
  const [apiStatus, setApiStatus] = useState<JarvisApi["apiStatus"]>(null);
  const [micPermission, setMicPermission] = useState("unknown");
  const [voices, setVoices] = useState<SpeechSynthesisVoice[]>([]);
  const [screenStream, setScreenStream] = useState<MediaStream | null>(null);
  const [sttSupported, setSttSupported] = useState(true);

  // refs mirror state for use inside async callbacks
  const settingsRef = useRef(settings);
  const statusRef = useRef<Status>("idle");
  const contentsRef = useRef<Content[]>([]);
  const messagesRef = useRef<ChatMessage[]>([]);
  const memoriesRef = useRef<Memory[]>([]);
  const formRef = useRef<ContactForm>(EMPTY_FORM);
  const pendingRef = useRef<Pending | null>(null);
  const screenRef = useRef<MediaStream | null>(null);
  const pathRef = useRef(pathname);
  const sessionIdRef = useRef(uid());
  const abortRef = useRef<AbortController | null>(null);
  const listenerRef = useRef(new SpeechListener());
  const speakerRef = useRef<Speaker | null>(null);
  const micRef = useRef<MicAnalyser | null>(null);
  const levelRef = useRef(0);
  const bandsRef = useRef<number[]>(new Array(32).fill(0));
  const wantListenRef = useRef(false); // user wants the mic on (continuous / wake modes)
  const pttRef = useRef(false); // a push-to-talk utterance is in progress
  const awakeUntilRef = useRef(0); // wake-word mode: accept commands without "Jarvis" until this time
  const lastSpokenRef = useRef("");
  const runIdRef = useRef(0);

  useEffect(() => { settingsRef.current = settings; }, [settings]);
  useEffect(() => { memoriesRef.current = memories; }, [memories]);
  useEffect(() => { messagesRef.current = messages; }, [messages]);
  useEffect(() => { formRef.current = form; }, [form]);
  useEffect(() => { pathRef.current = pathname; }, [pathname]);

  const setStatus = useCallback((s: Status) => { statusRef.current = s; setStatusState(s); }, []);

  // ---------- hydrate from storage ----------
  useEffect(() => {
    const s = load<Settings>("jarvis.settings", DEFAULT_SETTINGS);
    if (!ACCENTS.includes(s.accent)) s.accent = "cyan";
    setSettings(s);
    setMemories(loadArray<Memory>("jarvis.memories"));
    setNotes(loadArray<Note>("jarvis.notes"));
    setTimers(loadArray<Timer>("jarvis.timers").filter((t) => !t.done && t.endsAt > Date.now()));
    setSubmissions(loadArray<Submission>("jarvis.submissions"));
    setSessions(loadArray<Session>("jarvis.sessions"));
    if (s.historyEnabled) {
      const cur = load<{ id?: string; messages?: ChatMessage[]; contents?: Content[] }>("jarvis.current", {});
      if (cur.id) sessionIdRef.current = cur.id;
      if (Array.isArray(cur.messages)) setMessages(cur.messages);
      if (Array.isArray(cur.contents)) contentsRef.current = cur.contents;
    }
    setSttSupported(!!getRecognitionCtor());
    fetchStatus().then((st) => {
      setApiStatus(st);
      if (st && !st.models.includes(s.model)) setSettings((p) => ({ ...p, model: st.defaultModel }));
    });
    // voices load asynchronously in Chrome
    const loadVoices = () => setVoices(Speaker.voices());
    loadVoices();
    if (Speaker.supported()) window.speechSynthesis.onvoiceschanged = loadVoices;
    // mic permission state
    navigator.permissions?.query({ name: "microphone" as PermissionName }).then((p) => {
      setMicPermission(p.state);
      p.onchange = () => setMicPermission(p.state);
    }).catch(() => {});
    setHydrated(true);
  }, []);

  // persist
  useEffect(() => { if (hydrated) save("jarvis.settings", settings); }, [settings, hydrated]);
  useEffect(() => { if (hydrated) save("jarvis.memories", memories); }, [memories, hydrated]);
  useEffect(() => { if (hydrated) save("jarvis.notes", notes); }, [notes, hydrated]);
  useEffect(() => { if (hydrated) save("jarvis.timers", timers); }, [timers, hydrated]);
  useEffect(() => { if (hydrated) save("jarvis.submissions", submissions); }, [submissions, hydrated]);
  useEffect(() => { if (hydrated) save("jarvis.sessions", sessions); }, [sessions, hydrated]);
  const persistCurrent = useCallback(() => {
    if (!settingsRef.current.historyEnabled) return;
    save("jarvis.current", { id: sessionIdRef.current, messages: messagesRef.current.slice(-150), contents: contentsRef.current });
  }, []);
  useEffect(() => { if (hydrated) persistCurrent(); }, [messages, hydrated, persistCurrent]);

  // theme → CSS variables
  useEffect(() => {
    const [a, b] = ACCENT_RGB[settings.accent] ?? ACCENT_RGB.cyan;
    document.documentElement.style.setProperty("--accent", a);
    document.documentElement.style.setProperty("--accent2", b);
    document.documentElement.dataset.particles = settings.particles;
  }, [settings.accent, settings.particles]);

  // ---------- helpers ----------
  const log = useCallback((kind: string, detail: string, extra: Partial<Activity> = {}) => {
    setActivity((a) => [...a.slice(-199), { id: uid(), ts: Date.now(), kind, detail, ...extra }]);
  }, []);

  const addMessage = useCallback((m: Omit<ChatMessage, "id" | "ts">) => {
    const msg = { ...m, id: uid(), ts: Date.now() };
    messagesRef.current = [...messagesRef.current, msg].slice(-300);
    setMessages(messagesRef.current);
    return msg;
  }, []);

  const updateSettings = useCallback((p: Partial<Settings>) => setSettings((s) => ({ ...s, ...p })), []);

  // ---------- speaker ----------
  const getSpeaker = useCallback(() => {
    if (!speakerRef.current) {
      const sp = new Speaker();
      sp.onStateChange = (on) => {
        if (on) setStatus("speaking");
        else if (statusRef.current === "speaking") setStatus("idle");
      };
      sp.onBoundary = () => { levelRef.current = 0.9; };
      speakerRef.current = sp;
    }
    const sp = speakerRef.current;
    sp.rate = settingsRef.current.rate;
    sp.pitch = settingsRef.current.pitch;
    sp.voiceURI = settingsRef.current.voiceURI;
    return sp;
  }, [setStatus]);

  // ---------- listening ----------
  const stopMicViz = useCallback(() => { micRef.current?.stop(); levelRef.current = 0; }, []);

  const startMicViz = useCallback(async () => {
    // Android Chrome can't share the mic between SpeechRecognition and getUserMedia reliably.
    if (!settingsRef.current.micVisualizer || isAndroid()) return;
    if (!micRef.current) micRef.current = new MicAnalyser();
    const ok = await micRef.current.start();
    if (!ok) return;
    const pump = () => {
      if (!micRef.current || micRef.current.level === undefined) return;
      if (statusRef.current === "listening") { levelRef.current = micRef.current.level; bandsRef.current = micRef.current.bands; }
      if (listenerRef.current.active) requestAnimationFrame(pump);
    };
    pump();
  }, []);

  const handleRef = useRef<(text: string, fromVoice: boolean) => void>(() => {});

  const listen = useCallback(() => {
    const s = settingsRef.current;
    const continuous = s.mode !== "push-to-talk";
    const ok = listenerRef.current.start(s.lang, continuous, {
      onStart: () => {
        setMicPermission("granted");
        if (statusRef.current === "idle") setStatus("listening");
        startMicViz();
      },
      onPartial: (t) => {
        const st = statusRef.current;
        if (st === "listening" || st === "idle") setPartial(t);
      },
      onFinal: (t) => {
        setPartial("");
        handleRef.current(t, true);
      },
      onError: (code, msg) => {
        if (code === "not-allowed" || code === "service-not-allowed") {
          setMicPermission("denied");
          wantListenRef.current = false;
          addMessage({ role: "system", text: msg, ok: false });
        } else if (code === "unsupported") {
          setSttSupported(false);
          wantListenRef.current = false;
          addMessage({ role: "system", text: msg, ok: false });
        } else if (code !== "no-speech" && code !== "aborted" && msg) {
          log("error", msg, { ok: false });
          if (code === "network") addMessage({ role: "system", text: msg, ok: false });
        }
      },
      onEnd: () => {
        setPartial("");
        stopMicViz();
        pttRef.current = false;
        if (statusRef.current === "listening") setStatus("idle");
        // Keep the mic alive in continuous / wake-word modes while the page is visible.
        if (wantListenRef.current && document.visibilityState === "visible") {
          setTimeout(() => {
            if (wantListenRef.current && !listenerRef.current.active && document.visibilityState === "visible") {
              const st = statusRef.current;
              if (st === "idle" || st === "listening" || (settingsRef.current.bargeIn && st === "speaking")) listenRef.current();
            }
          }, 300);
        }
      },
    });
    if (ok) log("listen", continuous ? `Listening (${s.mode}, ${s.lang})` : `Listening once (${s.lang})`);
    return ok;
  }, [addMessage, log, setStatus, startMicViz, stopMicViz]);
  const listenRef = useRef(listen);
  useEffect(() => { listenRef.current = listen; }, [listen]);

  /** After JARVIS finishes speaking: resume listening if the mode wants it. */
  const afterReply = useCallback(() => {
    if (statusRef.current === "speaking") setStatus("idle");
    if (wantListenRef.current && !listenerRef.current.active && document.visibilityState === "visible") listenRef.current();
  }, [setStatus]);

  // pause mic when the tab is hidden (browsers block background recognition anyway)
  useEffect(() => {
    const onVis = () => {
      if (document.visibilityState === "hidden") listenerRef.current.stop(true);
      else if (wantListenRef.current && !listenerRef.current.active) listenRef.current();
    };
    document.addEventListener("visibilitychange", onVis);
    return () => document.removeEventListener("visibilitychange", onVis);
  }, []);

  // ---------- speaking ----------
  const speak = useCallback((text: string, force = false) => {
    if (!settingsRef.current.speakReplies && !force) return;
    if (!Speaker.supported()) return;
    const sp = getSpeaker();
    sp.onIdle = afterReply;
    lastSpokenRef.current = text.toLowerCase();
    sp.say(text);
  }, [afterReply, getSpeaker]);

  // ---------- confirmations ----------
  const askConfirm = useCallback((prompt: string, fromVoice: boolean, action?: () => void): Promise<boolean> => {
    return new Promise<boolean>((resolve) => {
      const p: Pending = {
        id: uid(),
        prompt,
        action,
        resolve: (ok) => {
          pendingRef.current = null;
          setPending(null);
          clearTimeout(timer);
          resolve(ok);
        },
      };
      const timer = setTimeout(() => p.resolve(false), 60_000);
      pendingRef.current = p;
      setPending(p);
      addMessage({ role: "jarvis", text: prompt });
      if (fromVoice) {
        speak(prompt + " Say yes or no.");
        // make sure we listen for the answer
        const sp = getSpeaker();
        sp.onIdle = () => {
          afterReply();
          if (!listenerRef.current.active) listenRef.current();
        };
      }
    });
  }, [addMessage, afterReply, getSpeaker, speak]);

  const answerPending = useCallback((yes: boolean) => {
    const p = pendingRef.current;
    if (!p) return;
    if (yes && p.action) {
      try { p.action(); } catch { /* ignore */ }
    }
    p.resolve(yes);
  }, []);

  // ---------- memories / notes / timers / form ----------
  const addMemory = useCallback((t: string) => {
    const text = t.trim();
    if (!text || isSensitive(text)) return false;
    setMemories((m) => [{ id: uid(), text, ts: Date.now() }, ...m].slice(0, 100));
    return true;
  }, []);
  const updateMemory = useCallback((id: string, t: string) => {
    if (!t.trim() || isSensitive(t)) return false;
    setMemories((m) => m.map((x) => (x.id === id ? { ...x, text: t.trim() } : x)));
    return true;
  }, []);
  const deleteMemory = useCallback((id: string) => setMemories((m) => m.filter((x) => x.id !== id)), []);
  const clearMemories = useCallback(() => setMemories([]), []);
  const addNote = useCallback((t: string) => setNotes((n) => [{ id: uid(), text: t.trim(), ts: Date.now() }, ...n]), []);
  const deleteNote = useCallback((id: string) => setNotes((n) => n.filter((x) => x.id !== id)), []);
  const addTimer = useCallback((seconds: number, label?: string) => {
    setTimers((t) => [...t, { id: uid(), label: label || `${Math.round(seconds / 60) >= 1 ? Math.round(seconds / 60) + " min" : seconds + " s"} timer`, total: seconds, endsAt: Date.now() + seconds * 1000, done: false }]);
  }, []);
  const cancelTimer = useCallback((id: string) => setTimers((t) => t.filter((x) => x.id !== id)), []);
  const pushCalc = useCallback((expr: string, result: string) => setCalcHistory((h) => [{ expr, result }, ...h].slice(0, 20)), []);
  const setForm = useCallback((f: Partial<ContactForm>) => setFormState((p) => { const n = { ...p, ...f }; formRef.current = n; return n; }), []);
  const submitForm = useCallback(() => {
    const f = formRef.current;
    if (!f.name.trim() || !f.email.trim() || !f.message.trim()) return { ok: false, message: "Name, email and message are required." };
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(f.email)) return { ok: false, message: "That email address doesn't look valid." };
    setSubmissions((s) => [{ ...f, id: uid(), ts: Date.now() }, ...s].slice(0, 50));
    setFormState(EMPTY_FORM);
    formRef.current = EMPTY_FORM;
    return { ok: true, message: "Your message was saved to the outbox on this device." };
  }, []);

  // timer ticking + alarm
  useEffect(() => {
    if (!timers.some((t) => !t.done)) return;
    const iv = setInterval(() => {
      const now = Date.now();
      setTimers((ts) => {
        let changed = false;
        const next = ts.map((t) => {
          if (!t.done && t.endsAt <= now) {
            changed = true;
            beep(4);
            setTimeout(() => {
              addMessage({ role: "system", text: `⏰ ${t.label} finished.` });
              speak(`Your ${t.label} is done.`, true);
            }, 0);
            return { ...t, done: true };
          }
          return t;
        });
        return changed ? next : ts;
      });
    }, 500);
    return () => clearInterval(iv);
  }, [timers, addMessage, speak]);

  // ---------- screen ----------
  const stopScreen = useCallback(() => {
    screenRef.current?.getTracks().forEach((t) => t.stop());
    screenRef.current = null;
    setScreenStream(null);
  }, []);
  const shareScreen = useCallback(async () => {
    try {
      const s = await startScreenShare();
      s.getVideoTracks()[0]?.addEventListener("ended", () => { screenRef.current = null; setScreenStream(null); log("vision", "Screen sharing ended"); });
      screenRef.current = s;
      setScreenStream(s);
      log("vision", "Screen sharing started");
      return true;
    } catch {
      log("vision", "Screen sharing was cancelled or blocked", { ok: false });
      return false;
    }
  }, [log]);

  const context = useCallback(() => ({
    page: (Object.entries(PAGE_PATHS).find(([, p]) => p === pathRef.current)?.[0] ?? pathRef.current) as string,
    accent: settingsRef.current.accent,
    time: new Date().toString(),
    language: settingsRef.current.lang,
    memories: settingsRef.current.memoryEnabled ? memoriesRef.current.map((m) => m.text) : [],
    conversationMode: settingsRef.current.mode,
    screenShareActive: !!screenRef.current,
  }), []);

  const analyzeImage = useCallback(async (base64: string, question: string, source: string) => {
    const t0 = performance.now();
    setStatus("thinking");
    let text = "";
    try {
      await streamChat(
        {
          model: settingsRef.current.model,
          mode: "vision",
          contents: [{ role: "user", parts: [{ inlineData: { mimeType: "image/jpeg", data: base64 } }, { text: question }] }],
          context: context(),
        },
        (e) => { if (e.type === "text") text += e.text; },
      );
      log("vision", `Analysed ${source}`, { ms: Math.round(performance.now() - t0), ok: true });
      return text.trim() || "I couldn't make out anything on that image.";
    } finally {
      if (statusRef.current === "thinking") setStatus("idle");
    }
  }, [context, log, setStatus]);

  // ---------- tool executor ----------
  const go = useCallback((path: string) => { if (pathRef.current !== path.split("#")[0]) router.push(path); }, [router]);

  const flashSection = useCallback((id: string) => {
    setFocusSection(id);
    setTimeout(() => {
      document.getElementById(id)?.scrollIntoView({ behavior: "smooth", block: "start" });
    }, 350);
    setTimeout(() => setFocusSection((c) => (c === id ? null : c)), 2600);
  }, []);

  const executeTool = useCallback(async (name: string, rawArgs: Record<string, unknown>, fromVoice: boolean): Promise<Record<string, unknown>> => {
    const v = validateToolCall(name, rawArgs);
    if (!v.ok) return { ok: false, error: v.error };
    const a = v.args as Record<string, any>; // eslint-disable-line @typescript-eslint/no-explicit-any
    const confirmNeeded = CONFIRM_TOOLS.has(name);

    switch (name) {
      case "navigate": {
        go(PAGE_PATHS[a.page as PageId]);
        return { ok: true, result: `Opened ${PAGE_LABEL[a.page as PageId]}.` };
      }
      case "open_section": {
        const page = SECTIONS[a.section as SectionId];
        go(PAGE_PATHS[page]);
        flashSection(a.section);
        return { ok: true, result: `Opened the ${a.section} section.` };
      }
      case "set_theme": {
        updateSettings({ ...(a.accent ? { accent: a.accent } : {}), ...(a.particles ? { particles: a.particles } : {}) });
        return { ok: true, result: `Theme updated${a.accent ? ` to ${a.accent}` : ""}${a.particles ? `, particles ${a.particles}` : ""}.` };
      }
      case "search_site": {
        const results = searchSite(a.query);
        setSearchResults({ query: a.query, results });
        return { ok: true, count: results.length, results: results.map((r) => ({ title: r.title, page: r.page, section: r.section, summary: r.text })) };
      }
      case "open_tool": {
        go("/tools");
        flashSection(a.tool);
        return { ok: true, result: `Opened the ${a.tool}.` };
      }
      case "start_timer": {
        addTimer(a.seconds, a.label);
        return { ok: true, result: `Timer started for ${a.seconds} seconds.` };
      }
      case "calculate": {
        try {
          const r = calculate(a.expression);
          pushCalc(a.expression, String(r));
          return { ok: true, expression: a.expression, value: r };
        } catch (e) {
          return { ok: false, error: (e as Error).message };
        }
      }
      case "convert_units": {
        try {
          const r = convert(a.value, a.from, a.to);
          return { ok: true, result: `${a.value} ${unitLabel(resolveUnit(a.from)!)} = ${r} ${unitLabel(resolveUnit(a.to)!)}` };
        } catch (e) {
          return { ok: false, error: (e as Error).message };
        }
      }
      case "add_note": {
        if (isSensitive(a.text)) return { ok: false, error: "That looks like a password or code, so I won't store it." };
        addNote(a.text);
        return { ok: true, result: "Note saved in Tools → Notes." };
      }
      case "fill_contact_form": {
        const fields = Object.entries(a).filter(([, v]) => v).map(([k, v]) => `${k}: ${v}`).join(", ");
        const ok = confirmNeeded && (await askConfirm(`Fill the contact form with ${fields}?`, fromVoice));
        if (!ok) return { ok: false, error: "The user declined." };
        setForm(Object.fromEntries(Object.entries(a).filter(([, v]) => v)) as Partial<ContactForm>);
        go("/contact");
        flashSection("contact-form");
        return { ok: true, result: "Form filled. It has not been submitted." };
      }
      case "submit_contact_form": {
        const f = formRef.current;
        if (!f.name || !f.email || !f.message) return { ok: false, error: "The form is missing name, email or message." };
        const ok = await askConfirm(`Submit the contact form from ${f.name} (${f.email})?`, fromVoice);
        if (!ok) return { ok: false, error: "The user declined." };
        const r = submitForm();
        return r.ok ? { ok: true, result: r.message } : { ok: false, error: r.message };
      }
      case "remember": {
        if (!settingsRef.current.memoryEnabled) return { ok: false, error: "Memory is turned off in the Memory Center." };
        return addMemory(a.fact) ? { ok: true, result: "Saved to memory." } : { ok: false, error: "That looks like a password, PIN or code, so I won't store it." };
      }
      case "forget": {
        const q = String(a.match).toLowerCase();
        const hit = memoriesRef.current.find((m) => m.text.toLowerCase().includes(q)) ?? memoriesRef.current.find((m) => q.split(/\s+/).some((w) => w.length > 3 && m.text.toLowerCase().includes(w)));
        if (!hit) return { ok: false, error: "No matching memory." };
        deleteMemory(hit.id);
        return { ok: true, result: `Forgot: ${hit.text}` };
      }
      case "scroll_page": {
        const el = document.getElementById("main-scroll") ?? document.scrollingElement;
        if (!el) return { ok: false, error: "Nothing to scroll." };
        const h = el.clientHeight * 0.8;
        const top = a.direction === "top" ? 0 : a.direction === "bottom" ? el.scrollHeight : el.scrollTop + (a.direction === "down" ? h : -h);
        el.scrollTo({ top, behavior: "smooth" });
        return { ok: true, result: `Scrolled ${a.direction}.` };
      }
      case "read_page": {
        const main = document.querySelector("main");
        const text = (main?.innerText ?? "").replace(/\n{2,}/g, "\n").slice(0, 4000);
        return { ok: true, page: context().page, text: redact(text) };
      }
      case "look_at_screen": {
        try {
          setStatus("executing");
          const shot = screenRef.current ? await frameFromStream(screenRef.current) : await snapshotPage();
          const source = screenRef.current ? "the shared screen" : "this website";
          addMessage({ role: "action", text: `Looking at ${source}`, ok: true, image: `data:image/jpeg;base64,${shot}` });
          const answer = await analyzeImage(shot, a.question, source);
          return { ok: true, source, answer };
        } catch (e) {
          return { ok: false, error: e instanceof ChatError ? e.message : `Couldn't capture the screen: ${(e as Error).message}` };
        }
      }
      case "set_voice": {
        updateSettings({ ...(a.rate !== undefined ? { rate: a.rate } : {}), ...(a.language ? { lang: a.language } : {}) });
        return { ok: true, result: "Voice settings updated." };
      }
      case "set_conversation_mode": {
        updateSettings({ mode: a.mode });
        settingsRef.current = { ...settingsRef.current, mode: a.mode };
        wantListenRef.current = a.mode !== "push-to-talk";
        return { ok: true, result: `Conversation mode is now ${a.mode}.` };
      }
      case "clear_conversation": {
        const ok = await askConfirm("Clear this conversation?", fromVoice);
        if (!ok) return { ok: false, error: "The user declined." };
        setTimeout(() => { contentsRef.current = []; messagesRef.current = []; setMessages([]); persistCurrent(); }, 1500);
        return { ok: true, result: "Conversation will be cleared." };
      }
      case "open_link": {
        let opened = false;
        const ok = await askConfirm(`Open ${a.url} in a new tab?`, fromVoice, () => { opened = !!window.open(a.url, "_blank", "noopener"); });
        if (!ok) return { ok: false, error: "The user declined." };
        if (!opened) addMessage({ role: "system", text: `Your browser blocked the pop-up. Tap to open: ${a.url}` });
        return { ok: true, result: opened ? "Link opened in a new tab." : "Browser blocked the pop-up; a link was shown instead." };
      }
      case "get_time":
        return { ok: true, time: new Date().toLocaleString() };
    }
    return { ok: false, error: "Not implemented." };
  }, [addMemory, addMessage, addNote, addTimer, analyzeImage, askConfirm, context, deleteMemory, flashSection, go, persistCurrent, pushCalc, setForm, setStatus, submitForm, updateSettings]);

  // ---------- the agent loop ----------
  const trimContents = (c: Content[]) => {
    let out = c.slice(-MAX_CONTENTS);
    // must start with a plain user text turn (not a function response)
    while (out.length && !(out[0].role === "user" && out[0].parts.some((p) => p.text))) out = out.slice(1);
    // drop old images to keep requests small
    return out.map((m, i) => (i < out.length - 2 ? { ...m, parts: m.parts.filter((p) => !p.inlineData).length ? m.parts.filter((p) => !p.inlineData) : [{ text: "[image]" }] } : m));
  };

  const runAgent = useCallback(async (text: string, fromVoice: boolean, image?: string) => {
    const runId = ++runIdRef.current;
    abortRef.current?.abort();
    const ac = new AbortController();
    abortRef.current = ac;
    const speakOut = (fromVoice || settingsRef.current.mode !== "push-to-talk") && settingsRef.current.speakReplies && Speaker.supported();
    const sp = speakOut ? getSpeaker() : null;
    if (sp) { sp.cancel(); sp.onIdle = afterReply; }

    setStatus("thinking");
    const userParts: Part[] = [];
    if (image) userParts.push({ inlineData: { mimeType: "image/jpeg", data: image } });
    userParts.push({ text });
    let contents: Content[] = trimContents([...contentsRef.current, { role: "user", parts: userParts }]);
    const t0 = performance.now();
    log("think", `Gemini (${settingsRef.current.model})`);

    let finalText = "";
    try {
      for (let step = 0; step < MAX_STEPS; step++) {
        let stepText = "";
        const calls: Part[] = [];
        let usage: { total?: number } | undefined;
        if (sp) sp.beginStream();
        await streamChat(
          { model: settingsRef.current.model, mode: "chat", contents, context: context() },
          (e: StreamEvent) => {
            if (runId !== runIdRef.current) return;
            if (e.type === "text") {
              stepText += e.text;
              setStreaming((finalText ? finalText + "\n\n" : "") + stepText);
              sp?.feed(e.text);
            } else if (e.type === "call") calls.push(e.part);
            else if (e.type === "done") usage = e.usage;
          },
          ac.signal,
        );
        if (runId !== runIdRef.current) return;
        if (sp) { sp.onIdle = calls.length ? undefined : afterReply; sp.endStream(); }
        log("reply", `Step ${step + 1}: ${calls.length ? calls.map((c) => c.functionCall!.name).join(", ") : "answer"}`, { ms: Math.round(performance.now() - t0), ok: true, ...(usage?.total ? { detail: `Step ${step + 1}: ${calls.length ? calls.map((c) => c.functionCall!.name).join(", ") : "answer"} · ${usage.total} tokens` } : {}) });

        const modelParts: Part[] = [];
        if (stepText) modelParts.push({ text: stepText });
        modelParts.push(...calls);
        if (!modelParts.length) modelParts.push({ text: "" });
        contents = [...contents, { role: "model", parts: modelParts }];
        if (stepText) finalText = finalText ? `${finalText}\n\n${stepText}` : stepText;

        if (!calls.length) break;

        setStatus("executing");
        const responses: Part[] = [];
        for (const c of calls) {
          const fc = c.functionCall!;
          const t1 = performance.now();
          const result = await executeTool(fc.name, fc.args ?? {}, fromVoice);
          if (runId !== runIdRef.current) return;
          const ok = result.ok !== false;
          addMessage({ role: "action", text: `${fc.name.replace(/_/g, " ")}${ok ? "" : ` — ${result.error}`}`, ok });
          log("tool", `${fc.name} ${JSON.stringify(fc.args ?? {}).slice(0, 120)}`, { ms: Math.round(performance.now() - t1), ok });
          responses.push({ functionResponse: { name: fc.name, response: result } });
        }
        contents = [...contents, { role: "user", parts: responses }];
        setStatus("thinking");
        if (sp && !sp.isSpeaking) sp.cancel();
        if (sp) sp.onIdle = afterReply;
      }
      contentsRef.current = trimContents(contents);
      const reply = finalText.trim() || "Done.";
      setStreaming("");
      addMessage({ role: "jarvis", text: reply });
      if (!sp || !sp.isSpeaking) {
        if (statusRef.current !== "speaking") setStatus("idle");
        if (sp) afterReply();
      }
    } catch (e) {
      if ((e as Error).name === "AbortError" || runId !== runIdRef.current) return;
      setStreaming("");
      const msg = e instanceof ChatError ? e.message : "Something went wrong talking to Gemini.";
      if (finalText) addMessage({ role: "jarvis", text: finalText });
      addMessage({ role: "system", text: msg, ok: false });
      log("error", msg, { ok: false });
      setStatus("idle");
      if (speakOut) speak(e instanceof ChatError && e.code === "no_key" ? "My Gemini brain isn't configured on the server yet." : msg);
    }
  }, [addMessage, afterReply, context, executeTool, getSpeaker, log, setStatus, speak]);

  // ---------- input handling ----------
  const stopAll = useCallback(() => {
    runIdRef.current++;
    abortRef.current?.abort();
    speakerRef.current?.cancel();
    pendingRef.current?.resolve(false);
    setStreaming("");
    setPartial("");
    setStatus("idle");
    log("stop", "Stopped speaking and cancelled the current task");
  }, [log, setStatus]);

  const handle = useCallback((raw: string, fromVoice: boolean, image?: string) => {
    const text = raw.trim();
    if (!text) return;
    const s = settingsRef.current;

    // A confirmation is waiting: only yes / no count.
    if (pendingRef.current) {
      if (isYes(text)) { addMessage({ role: "user", text }); answerPending(true); }
      else if (isNo(text)) { addMessage({ role: "user", text }); answerPending(false); }
      else if (fromVoice) speak("Please say yes or no.");
      return;
    }

    // Interruption: speech while JARVIS is busy.
    const busy = statusRef.current === "speaking" || statusRef.current === "thinking" || statusRef.current === "executing";
    if (fromVoice && busy) {
      const lower = text.toLowerCase();
      // ignore JARVIS hearing its own voice through the speakers
      if (lastSpokenRef.current && lastSpokenRef.current.includes(lower.slice(0, 40))) return;
      const intent = parseLocalIntent(text);
      if (intent?.kind === "stop") { stopAll(); return; }
      if (!s.bargeIn) return;
      stopAll();
    }

    let command = text;
    if (fromVoice && s.mode === "wake-word") {
      const stripped = stripWake(text);
      if (stripped === null && Date.now() > awakeUntilRef.current) return; // not addressed to JARVIS
      if (stripped !== null) command = stripped;
    }

    const intent = parseLocalIntent(fromVoice && s.mode === "wake-word" ? `jarvis ${command}` : text);
    if (intent) {
      if (intent.kind === "wake") {
        awakeUntilRef.current = Date.now() + 10_000;
        addMessage({ role: "user", text });
        addMessage({ role: "jarvis", text: "Yes, I'm listening." });
        log("intent", "Wake word");
        if (fromVoice) speak("Yes, I'm listening.", true);
        if (s.mode === "push-to-talk" && fromVoice) {
          const sp = getSpeaker();
          sp.onIdle = () => { afterReply(); listenRef.current(); };
        }
        return;
      }
      if (intent.kind === "stop") { addMessage({ role: "user", text }); stopAll(); return; }
      if (intent.kind === "navigate") {
        addMessage({ role: "user", text });
        go(PAGE_PATHS[intent.page]);
        const reply = `Opening ${PAGE_LABEL[intent.page]}.`;
        addMessage({ role: "action", text: `navigate ${intent.page}`, ok: true });
        addMessage({ role: "jarvis", text: reply });
        log("intent", `Local navigation → ${intent.page}`, { ok: true });
        contentsRef.current = trimContents([...contentsRef.current, { role: "user", parts: [{ text }] }, { role: "model", parts: [{ text: reply }] }]);
        if (fromVoice || s.mode !== "push-to-talk") speak(reply);
        return;
      }
      if (intent.kind === "time") {
        addMessage({ role: "user", text });
        const reply = `It's ${new Date().toLocaleTimeString([], { hour: "numeric", minute: "2-digit" })}.`;
        addMessage({ role: "jarvis", text: reply });
        if (fromVoice || s.mode !== "push-to-talk") speak(reply);
        return;
      }
    }

    awakeUntilRef.current = 0;
    addMessage({ role: "user", text: command, image: image ? `data:image/jpeg;base64,${image}` : undefined });
    if (apiStatus && !apiStatus.geminiConfigured) {
      const msg = "My Gemini brain isn't configured on this server yet (GEMINI_API_KEY is missing). Navigation, stop and time commands still work.";
      addMessage({ role: "system", text: msg, ok: false });
      if (fromVoice) speak("My Gemini brain isn't configured on this server yet.");
      return;
    }
    runAgent(command, fromVoice, image);
  }, [addMessage, afterReply, answerPending, apiStatus, getSpeaker, go, log, runAgent, speak, stopAll]);

  useEffect(() => { handleRef.current = (t, v) => handle(t, v); }, [handle]);

  const sendText = useCallback((text: string, opts?: { speak?: boolean; image?: string }) => handle(text, !!opts?.speak, opts?.image), [handle]);

  const toggleMic = useCallback(() => {
    // Unlock speech synthesis on iOS/Chrome with a user gesture.
    if (Speaker.supported() && !speakerRef.current) getSpeaker();
    const st = statusRef.current;
    if (st === "speaking" || st === "thinking" || st === "executing") {
      stopAll();
      listenRef.current();
      return;
    }
    const mode = settingsRef.current.mode;
    if (mode === "push-to-talk") {
      if (listenerRef.current.active) { listenerRef.current.stop(); return; }
      pttRef.current = true;
      listenRef.current();
    } else {
      if (wantListenRef.current) {
        wantListenRef.current = false;
        listenerRef.current.stop(true);
        setStatus("idle");
        log("listen", "Microphone off");
      } else {
        wantListenRef.current = true;
        listenRef.current();
      }
    }
  }, [getSpeaker, log, setStatus, stopAll]);

  // mode switched in settings: turn continuous listening off when going back to push-to-talk
  useEffect(() => {
    if (settings.mode === "push-to-talk" && wantListenRef.current) {
      wantListenRef.current = false;
      listenerRef.current.stop(true);
    }
  }, [settings.mode]);

  const emergencyStop = useCallback(() => {
    wantListenRef.current = false;
    listenerRef.current.stop(true);
    stopMicViz();
    stopAll();
    stopScreen();
    addMessage({ role: "system", text: "Emergency stop: microphone, speech, screen sharing and all actions halted." });
    log("stop", "EMERGENCY STOP", { ok: true });
  }, [addMessage, log, stopAll, stopMicViz, stopScreen]);

  // ---------- sessions ----------
  const archiveCurrent = useCallback(() => {
    const msgs = messagesRef.current.filter((m) => m.role !== "system");
    if (!msgs.length || !settingsRef.current.historyEnabled) return;
    const title = (msgs.find((m) => m.role === "user")?.text ?? "Conversation").slice(0, 60);
    const sess: Session = { id: sessionIdRef.current, title, ts: Date.now(), messages: messagesRef.current.map((m) => ({ ...m, image: undefined })), contents: contentsRef.current.map((c) => ({ ...c, parts: c.parts.filter((p) => !p.inlineData) })).filter((c) => c.parts.length) };
    setSessions((s) => [sess, ...s.filter((x) => x.id !== sess.id)].slice(0, 25));
  }, []);
  const newChat = useCallback(() => {
    stopAll();
    archiveCurrent();
    sessionIdRef.current = uid();
    contentsRef.current = [];
    messagesRef.current = [];
    setMessages([]);
  }, [archiveCurrent, stopAll]);
  const openSession = useCallback((id: string) => {
    const s = sessions.find((x) => x.id === id);
    if (!s) return;
    stopAll();
    archiveCurrent();
    sessionIdRef.current = s.id;
    contentsRef.current = s.contents;
    messagesRef.current = s.messages;
    setMessages(s.messages);
  }, [archiveCurrent, sessions, stopAll]);
  const deleteSession = useCallback((id: string) => setSessions((s) => s.filter((x) => x.id !== id)), []);
  const clearHistory = useCallback(() => {
    setSessions([]);
    contentsRef.current = [];
    messagesRef.current = [];
    setMessages([]);
    save("jarvis.current", {});
  }, []);

  const testVoice = useCallback((text?: string) => {
    speak(text ?? "Hello, I am JARVIS. Main aapki kya madad kar sakta hoon?", true);
  }, [speak]);

  const api = useMemo<JarvisApi>(() => ({
    status, settings, updateSettings, messages, partial, streaming, activity,
    memories, addMemory, updateMemory, deleteMemory, clearMemories,
    notes, addNote, deleteNote, timers, addTimer, cancelTimer, calcHistory, pushCalc,
    form, setForm, submissions, submitForm,
    sessions, newChat, openSession, deleteSession, clearHistory,
    pending, answerPending, searchResults, closeSearch: () => setSearchResults(null), focusSection,
    apiStatus, micPermission, sttSupported, voices, screenStream, levelRef, bandsRef,
    toggleMic, stopAll, emergencyStop, sendText, shareScreen, stopScreen, analyzeImage, testVoice,
  }), [status, settings, updateSettings, messages, partial, streaming, activity, memories, addMemory, updateMemory, deleteMemory, clearMemories, notes, addNote, deleteNote, timers, addTimer, cancelTimer, calcHistory, pushCalc, form, setForm, submissions, submitForm, sessions, newChat, openSession, deleteSession, clearHistory, pending, answerPending, searchResults, focusSection, apiStatus, micPermission, sttSupported, voices, screenStream, toggleMic, stopAll, emergencyStop, sendText, shareScreen, stopScreen, analyzeImage, testVoice]);

  return <Ctx.Provider value={api}>{children}</Ctx.Provider>;
}
