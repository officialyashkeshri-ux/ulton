"use client";

import { create } from "zustand";
import { createJSONStorage, persist } from "zustand/middleware";
import type { ClientTurn } from "@/lib/protocol";
import type { LanguageMode } from "@/lib/text";
import type { PageId, ThemeId } from "@/lib/tools";
import type { SearchResult } from "@/lib/siteIndex";

export type Phase = "idle" | "listening" | "thinking" | "speaking" | "processing";

export interface Message {
  id: string;
  role: "user" | "jarvis" | "action" | "system";
  text: string;
  time: number;
  ok?: boolean;
  streaming?: boolean;
  hasImage?: boolean;
}

export interface Session { id: string; title: string; createdAt: number; updatedAt: number; messages: Message[]; turns: ClientTurn[] }
export interface Memory { id: string; key: string; value: string; updatedAt: number }
export interface Activity { id: string; time: number; kind: "tool" | "ai" | "voice" | "error" | "system" | "vision"; title: string; detail?: string; ok?: boolean; ms?: number }
export interface Note { id: string; text: string; time: number }
export interface Mission { id: string; name: string; email: string; subject: string; priority: string; message: string; time: number }
export interface FormDraft { name: string; email: string; subject: string; priority: string; message: string }

export interface Settings {
  model: string;
  language: LanguageMode;
  voiceURI: string;
  rate: number;
  pitch: number;
  speakReplies: boolean;
  continuous: boolean;
  wakeWord: boolean;
  interruption: boolean;
  audioReactive: boolean;
  theme: ThemeId;
  memoryEnabled: boolean;
  accessCode: string;
  reducedMotion: boolean;
}

export const DEFAULT_SETTINGS: Settings = {
  model: "",
  language: "auto",
  voiceURI: "",
  rate: 1.05,
  pitch: 0.95,
  speakReplies: true,
  continuous: false,
  wakeWord: false,
  interruption: true,
  audioReactive: true,
  theme: "arc",
  memoryEnabled: true,
  accessCode: "",
  reducedMotion: false,
};

export interface Confirmation { id: string; title: string; prompt: string; detail?: string; resolve: (yes: boolean) => void }
export interface ServerStatus { reachable: boolean; configured: boolean; accessCodeRequired: boolean; defaultModel: string; checked: boolean }
export interface Timer { label: string; durationSec: number; endsAt: number | null; remainingSec: number; done: boolean }

const uid = () => (typeof crypto !== "undefined" && "randomUUID" in crypto ? crypto.randomUUID() : Math.random().toString(36).slice(2));
export const newId = uid;

const newSession = (): Session => ({ id: uid(), title: "New conversation", createdAt: Date.now(), updatedAt: Date.now(), messages: [], turns: [] });

interface State {
  // persisted
  sessions: Session[];
  currentId: string;
  settings: Settings;
  memories: Memory[];
  activity: Activity[];
  notes: Note[];
  missions: Mission[];
  timer: Timer | null;
  // transient
  phase: Phase;
  interim: string;
  page: PageId;
  confirmation: Confirmation | null;
  search: { query: string; results: SearchResult[] } | null;
  highlight: string | null;
  status: ServerStatus;
  micPermission: "unknown" | "granted" | "denied" | "prompt" | "unsupported";
  listeningActive: boolean;
  formDraft: FormDraft;
  toast: { id: string; text: string; tone: "info" | "ok" | "warn" } | null;
  visionSource: "none" | "screen" | "image";
  lastLatencyMs: number | null;
  activeModel: string;

  // actions
  current: () => Session;
  addMessage: (m: Omit<Message, "id" | "time"> & { id?: string }) => string;
  patchMessage: (id: string, patch: Partial<Message>) => void;
  pushTurn: (t: ClientTurn) => void;
  newChat: () => void;
  selectChat: (id: string) => void;
  deleteChat: (id: string) => void;
  clearChats: () => void;
  setSettings: (p: Partial<Settings>) => void;
  remember: (key: string, value: string) => Memory;
  forget: (fragment: string) => number;
  updateMemory: (id: string, key: string, value: string) => void;
  deleteMemory: (id: string) => void;
  log: (a: Omit<Activity, "id" | "time">) => void;
  clearActivity: () => void;
  addNote: (text: string) => Note;
  deleteNote: (id: string) => void;
  startTimer: (seconds: number, label: string) => void;
  stopTimer: () => void;
  set: (p: Partial<State>) => void;
  notify: (text: string, tone?: "info" | "ok" | "warn") => void;
  submitMission: () => Mission | null;
  wipeAll: () => void;
}

const first = newSession();

/**
 * zustand's persist writes on every change, even before rehydration. Any update made during the
 * first render (e.g. recording the current page) would overwrite saved data with defaults, so
 * writes are held back until the saved state has been loaded.
 */
let hydrated = false;
const guardedStorage = {
  getItem: (name: string) => localStorage.getItem(name),
  setItem: (name: string, value: string) => { if (hydrated) localStorage.setItem(name, value); },
  removeItem: (name: string) => localStorage.removeItem(name),
};

export const useJarvis = create<State>()(
  persist(
    (set, get) => ({
      sessions: [first],
      currentId: first.id,
      settings: DEFAULT_SETTINGS,
      memories: [],
      activity: [],
      notes: [],
      missions: [],
      timer: null,
      phase: "idle",
      interim: "",
      page: "command",
      confirmation: null,
      search: null,
      highlight: null,
      status: { reachable: false, configured: false, accessCodeRequired: false, defaultModel: "", checked: false },
      micPermission: "unknown",
      listeningActive: false,
      formDraft: { name: "", email: "", subject: "", priority: "normal", message: "" },
      toast: null,
      visionSource: "none",
      lastLatencyMs: null,
      activeModel: "",

      current: () => {
        const s = get();
        return s.sessions.find((x) => x.id === s.currentId) ?? s.sessions[0];
      },
      addMessage: (m) => {
        const id = m.id ?? uid();
        set((s) => ({
          sessions: s.sessions.map((x) => {
            if (x.id !== s.currentId) return x;
            const title = x.messages.length === 0 && m.role === "user" ? m.text.slice(0, 60) : x.title;
            return { ...x, title, updatedAt: Date.now(), messages: [...x.messages, { ...m, id, time: Date.now() }].slice(-300) };
          }),
        }));
        return id;
      },
      patchMessage: (id, patch) =>
        set((s) => ({
          sessions: s.sessions.map((x) => (x.id !== s.currentId ? x : { ...x, messages: x.messages.map((m) => (m.id === id ? { ...m, ...patch } : m)) })),
        })),
      pushTurn: (t) =>
        set((s) => ({
          sessions: s.sessions.map((x) => {
            if (x.id !== s.currentId) return x;
            // Images are sent once; don't keep megabytes of base64 in stored history.
            const stored = t.role === "user" && t.image ? { role: "user" as const, text: `${t.text} [image was attached]` } : t;
            return { ...x, turns: [...x.turns, stored].slice(-80), updatedAt: Date.now() };
          }),
        })),
      newChat: () => {
        const cur = get().current();
        if (cur.messages.length === 0) return;
        const s = newSession();
        set((st) => ({ sessions: [s, ...st.sessions].slice(0, 50), currentId: s.id }));
      },
      selectChat: (id) => set({ currentId: id }),
      deleteChat: (id) =>
        set((s) => {
          const rest = s.sessions.filter((x) => x.id !== id);
          const sessions = rest.length ? rest : [newSession()];
          return { sessions, currentId: s.currentId === id ? sessions[0].id : s.currentId };
        }),
      clearChats: () => { const s = newSession(); set({ sessions: [s], currentId: s.id }); },
      setSettings: (p) => set((s) => ({ settings: { ...s.settings, ...p } })),
      remember: (key, value) => {
        const k = key.trim().toLowerCase().slice(0, 80);
        const existing = get().memories.find((m) => m.key === k);
        const mem: Memory = { id: existing?.id ?? uid(), key: k, value: value.trim().slice(0, 500), updatedAt: Date.now() };
        set((s) => ({ memories: [mem, ...s.memories.filter((m) => m.key !== k)] }));
        return mem;
      },
      forget: (fragment) => {
        const f = fragment.trim().toLowerCase();
        const before = get().memories.length;
        set((s) => ({ memories: s.memories.filter((m) => !m.key.includes(f) && !m.value.toLowerCase().includes(f)) }));
        return before - get().memories.length;
      },
      updateMemory: (id, key, value) => set((s) => ({ memories: s.memories.map((m) => (m.id === id ? { ...m, key: key.trim().toLowerCase(), value: value.trim(), updatedAt: Date.now() } : m)) })),
      deleteMemory: (id) => set((s) => ({ memories: s.memories.filter((m) => m.id !== id) })),
      log: (a) => set((s) => ({ activity: [{ ...a, id: uid(), time: Date.now() }, ...s.activity].slice(0, 300) })),
      clearActivity: () => set({ activity: [] }),
      addNote: (text) => {
        const n = { id: uid(), text: text.trim().slice(0, 2000), time: Date.now() };
        set((s) => ({ notes: [n, ...s.notes] }));
        return n;
      },
      deleteNote: (id) => set((s) => ({ notes: s.notes.filter((n) => n.id !== id) })),
      startTimer: (seconds, label) => set({ timer: { label, durationSec: seconds, endsAt: Date.now() + seconds * 1000, remainingSec: seconds, done: false } }),
      stopTimer: () => set({ timer: null }),
      set: (p) => set(p),
      notify: (text, tone = "info") => set({ toast: { id: uid(), text, tone } }),
      submitMission: () => {
        const d = get().formDraft;
        if (!d.name.trim() || !d.subject.trim() || !d.message.trim()) return null;
        const m: Mission = { id: uid(), ...d, time: Date.now() };
        set((s) => ({ missions: [m, ...s.missions].slice(0, 100), formDraft: { name: "", email: "", subject: "", priority: "normal", message: "" } }));
        return m;
      },
      wipeAll: () => {
        const s = newSession();
        set({ sessions: [s], currentId: s.id, memories: [], activity: [], notes: [], missions: [], timer: null, settings: DEFAULT_SETTINGS });
      },
    }),
    {
      name: "jarvis-web-v1",
      skipHydration: true, // rehydrated after mount so server and client HTML match
      storage: createJSONStorage(() => guardedStorage),
      onRehydrateStorage: () => () => { hydrated = true; },
      partialize: (s) => ({
        sessions: s.sessions, currentId: s.currentId, settings: s.settings, memories: s.memories,
        activity: s.activity.slice(0, 150), notes: s.notes, missions: s.missions, timer: s.timer,
      }),
      merge: (persisted, current) => {
        const p = persisted as Partial<State>;
        return { ...current, ...p, settings: { ...DEFAULT_SETTINGS, ...(p.settings ?? {}) } };
      },
    },
  ),
);

export const jarvis = () => useJarvis.getState();
