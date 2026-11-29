"use client";

import { AnimatePresence, motion } from "framer-motion";
import { useEffect, useRef, useState } from "react";
import { ask, interrupt, startListening, stopListening } from "@/agent/agent";
import { capabilities, speaker } from "@/agent/voice";
import { useJarvis, type Message, type Phase } from "@/state/store";
import { Markdown } from "./Markdown";
import { Chip, Panel, Toggle } from "./Panel";

export const PHASE_LABEL: Record<Phase, string> = {
  idle: "STANDBY",
  listening: "LISTENING",
  thinking: "THINKING",
  speaking: "SPEAKING",
  processing: "EXECUTING",
};

const NO_MESSAGES: Message[] = [];

// ------------------------------------------------------------------ conversation
export function ConversationPanel({ className = "" }: { className?: string }) {
  const messages = useJarvis((s) => s.sessions.find((x) => x.id === s.currentId)?.messages ?? NO_MESSAGES);
  const interim = useJarvis((s) => s.interim);
  const newChat = useJarvis((s) => s.newChat);
  const [text, setText] = useState("");
  const list = useRef<HTMLDivElement>(null);
  const lastText = messages[messages.length - 1]?.text;
  useEffect(() => { list.current?.scrollTo({ top: list.current.scrollHeight, behavior: "smooth" }); }, [messages.length, lastText, interim]);

  const send = () => {
    const t = text.trim();
    if (!t) return;
    setText("");
    void ask(t, { typed: true });
  };

  return (
    <Panel section="conversation" title="AI Conversation" className={`flex min-h-[420px] flex-col ${className}`}
      right={<button className="btn-hud !px-3 !py-1" onClick={newChat} aria-label="Start a new chat">New chat</button>}>
      <div ref={list} className="thin-scroll -mx-1 flex-1 space-y-3 overflow-y-auto px-1 pb-2" data-testid="messages" aria-live="polite">
        {messages.length === 0 && (
          <div className="space-y-2 pt-2 text-dim">
            <p>Talk or type. English, हिन्दी and Hinglish all work.</p>
            {["What can you do?", "Switch to the crimson theme", "Start a 2 minute timer for tea", "Explain closures in JavaScript with an example", "मुझे आज के लिए एक प्लान बनाओ"].map((q) => (
              <button key={q} onClick={() => void ask(q)} className="block w-full rounded-xl border border-primary/15 bg-black/20 px-3 py-2 text-left text-sm text-ink/90 transition hover:border-primary/50">{q}</button>
            ))}
          </div>
        )}
        <AnimatePresence initial={false}>
          {messages.map((m) => <Bubble key={m.id} m={m} />)}
        </AnimatePresence>
        {interim && <p className="text-right italic text-primary/80" data-testid="interim">{interim}…</p>}
      </div>
      <form className="mt-2 flex gap-2" onSubmit={(e) => { e.preventDefault(); send(); }}>
        <label htmlFor="chat-input" className="sr-only">Message JARVIS</label>
        <textarea id="chat-input" data-testid="chat-input" rows={1} value={text} onChange={(e) => setText(e.target.value)} placeholder="Message JARVIS…"
          onKeyDown={(e) => { if (e.key === "Enter" && !e.shiftKey) { e.preventDefault(); send(); } }}
          className="field max-h-32 min-h-[44px] flex-1 resize-none" />
        <button type="submit" className="btn-hud btn-solid" disabled={!text.trim()} aria-label="Send message">Send</button>
      </form>
    </Panel>
  );
}

function Bubble({ m }: { m: Message }) {
  if (m.role === "action" || m.role === "system") {
    return (
      <motion.div initial={{ opacity: 0, y: 6 }} animate={{ opacity: 1, y: 0 }} data-role={m.role}
        className={`font-mono text-[11.5px] tracking-wide ${m.role === "system" ? "text-warm" : m.ok ? "text-ok/90" : "text-bad/90"}`}>
        {m.role === "action" ? (m.ok ? "▸ " : "✕ ") : "! "}{m.text}
      </motion.div>
    );
  }
  const user = m.role === "user";
  return (
    <motion.div initial={{ opacity: 0, y: 8, scale: 0.98 }} animate={{ opacity: 1, y: 0, scale: 1 }} className={`flex ${user ? "justify-end" : "justify-start"}`} data-role={m.role}>
      <div className={`max-w-[88%] rounded-2xl border px-4 py-2.5 leading-snug ${user ? "rounded-br-sm border-secondary/50 bg-secondary/15" : "rounded-bl-sm border-primary/25 bg-black/30"}`}>
        {user ? <p className="whitespace-pre-wrap">{m.hasImage ? "🖼 " : ""}{m.text}</p> : <Markdown text={m.text} />}
        {m.streaming && <span className="ml-1 inline-block h-3 w-1.5 animate-pulse bg-primary align-middle" />}
      </div>
    </motion.div>
  );
}

// ------------------------------------------------------------------ voice command centre
export function VoiceDeck() {
  const s = useJarvis();
  const [caps, setCaps] = useState<ReturnType<typeof capabilities> | null>(null);
  useEffect(() => setCaps(capabilities()), []);
  const active = s.listeningActive;
  const langs = [["auto", "Auto"], ["en", "English"], ["hi", "हिन्दी"], ["hinglish", "Hinglish"]] as const;

  return (
    <Panel section="voice" title="Voice Command Center">
      <div className="flex flex-wrap items-center justify-center gap-3">
        <motion.button whileTap={{ scale: 0.94 }} data-testid="mic-button" aria-pressed={active} aria-label={active ? "Stop listening" : "Start listening"}
          onClick={() => (active ? stopListening() : void startListening())}
          className={`relative grid h-16 w-16 place-items-center rounded-full border-2 transition ${active ? "border-primary bg-primary text-bg shadow-[0_0_40px_var(--c-primary)]" : "border-primary/60 bg-primary/10 text-primary"}`}>
          {active && <span className="absolute inset-0 animate-ping rounded-full border border-primary" />}
          <MicIcon />
        </motion.button>
        <button className="btn-hud" onClick={() => interrupt("button")} disabled={s.phase === "idle" || s.phase === "listening"} data-testid="stop-button">■ Stop</button>
      </div>
      <div className="mt-4 flex flex-wrap justify-center gap-2">
        {langs.map(([v, l]) => <Chip key={v} active={s.settings.language === v} onClick={() => s.setSettings({ language: v })} testId={`lang-${v}`}>{l}</Chip>)}
      </div>
      <div className="mt-3 divide-y divide-primary/10">
        <Toggle label="Continuous conversation" hint="Keep listening while this tab is open" checked={s.settings.continuous} onChange={(v) => { s.setSettings({ continuous: v }); if (active) { stopListening(); } }} testId="toggle-continuous" />
        <Toggle label="Require “Hey Jarvis”" hint="Only respond when addressed (continuous mode)" checked={s.settings.wakeWord} onChange={(v) => s.setSettings({ wakeWord: v })} />
        <Toggle label="Speak replies" checked={s.settings.speakReplies} onChange={(v) => { s.setSettings({ speakReplies: v }); if (!v) speaker.cancel(); }} />
      </div>
      {caps && !caps.recognition && (
        <p className="mt-3 rounded-xl border border-warm/40 bg-warm/10 p-3 text-sm text-warm" role="status">
          This browser has no speech recognition (Firefox, some in-app browsers). Type instead, or open JARVIS in Chrome, Edge or Safari.
        </p>
      )}
      {caps && !caps.secure && (
        <p className="mt-3 rounded-xl border border-bad/40 bg-bad/10 p-3 text-sm text-bad">Microphone access requires HTTPS (or localhost).</p>
      )}
      {s.micPermission === "denied" && (
        <p className="mt-3 rounded-xl border border-bad/40 bg-bad/10 p-3 text-sm text-bad">Microphone blocked. Click the lock icon in the address bar → Site settings → Microphone → Allow, then reload.</p>
      )}
    </Panel>
  );
}

export function MicIcon({ className = "h-7 w-7" }: { className?: string }) {
  return (
    <svg viewBox="0 0 24 24" className={className} fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" aria-hidden>
      <rect x="9" y="2.5" width="6" height="12" rx="3" />
      <path d="M5 11a7 7 0 0 0 14 0M12 18v3.5" />
    </svg>
  );
}

// ------------------------------------------------------------------ activity
export function ActivityFeed({ limit = 12, className = "" }: { limit?: number; className?: string }) {
  const activity = useJarvis((s) => s.activity);
  const kindColor: Record<string, string> = { tool: "text-primary", ai: "text-secondary", voice: "text-ink", error: "text-bad", system: "text-dim", vision: "text-accent" };
  return (
    <Panel section="activity" title="AI Activity Monitor" className={className}>
      <ol className="thin-scroll max-h-72 space-y-2 overflow-y-auto pr-1" data-testid="activity">
        {activity.length === 0 && <li className="text-sm text-dim">No activity yet.</li>}
        {activity.slice(0, limit).map((a) => (
          <li key={a.id} className="border-l-2 border-primary/25 pl-3">
            <div className="flex items-center justify-between gap-2 font-mono text-[11px] uppercase tracking-wider">
              <span className={kindColor[a.kind]}>{a.ok === false ? "✕ " : ""}{a.title}</span>
              <span className="text-dim">{a.ms != null ? `${a.ms}ms · ` : ""}{new Date(a.time).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit", second: "2-digit" })}</span>
            </div>
            {a.detail && <p className="truncate text-sm text-dim">{a.detail}</p>}
          </li>
        ))}
      </ol>
    </Panel>
  );
}

// ------------------------------------------------------------------ system status
export function StatusPanel() {
  const status = useJarvis((s) => s.status);
  const model = useJarvis((s) => s.activeModel || s.settings.model);
  const latency = useJarvis((s) => s.lastLatencyMs);
  const mic = useJarvis((s) => s.micPermission);
  const phase = useJarvis((s) => s.phase);
  const memories = useJarvis((s) => s.memories.length);
  const [caps, setCaps] = useState<ReturnType<typeof capabilities> | null>(null);
  useEffect(() => setCaps(capabilities()), []);
  const rows: [string, string, "ok" | "warn" | "bad" | "dim"][] = [
    ["AI core", !status.checked ? "checking…" : !status.reachable ? "server offline" : status.configured ? "Gemini linked" : "no API key", !status.checked ? "dim" : status.configured ? "ok" : "bad"],
    ["Model", model || status.defaultModel || "-", "dim"],
    ["First token", latency != null ? `${latency} ms` : "-", latency != null && latency < 2500 ? "ok" : "dim"],
    ["Speech input", caps ? (caps.recognition ? "available" : "unsupported") : "…", caps?.recognition ? "ok" : "warn"],
    ["Speech output", caps ? (caps.synthesis ? "available" : "unsupported") : "…", caps?.synthesis ? "ok" : "warn"],
    ["Microphone", mic, mic === "granted" ? "ok" : mic === "denied" ? "bad" : "dim"],
    ["Rendering", caps ? (caps.webgl ? "WebGL 3D" : "2D fallback") : "…", "dim"],
    ["Memories", String(memories), "dim"],
    ["State", PHASE_LABEL[phase], "ok"],
  ];
  const tone = { ok: "text-ok", warn: "text-warm", bad: "text-bad", dim: "text-ink/80" };
  return (
    <Panel section="status" title="System Status">
      <dl className="grid grid-cols-2 gap-x-4 gap-y-1.5 text-sm" data-testid="status">
        {rows.map(([k, v, t]) => (
          <div key={k} className="contents">
            <dt className="text-dim">{k}</dt>
            <dd className={`text-right font-mono text-[12px] ${tone[t]}`}>{v}</dd>
          </div>
        ))}
      </dl>
    </Panel>
  );
}

export function PhaseReadout() {
  const phase = useJarvis((s) => s.phase);
  const interim = useJarvis((s) => s.interim);
  const last = useJarvis((s) => [...(s.sessions.find((x) => x.id === s.currentId)?.messages ?? [])].reverse().find((m) => m.role === "jarvis" || m.role === "user"));
  return (
    <div className="pointer-events-none text-center" aria-live="polite">
      <AnimatePresence mode="wait">
        <motion.p key={phase} initial={{ opacity: 0, letterSpacing: "0.6em" }} animate={{ opacity: 1, letterSpacing: "0.38em" }} exit={{ opacity: 0 }}
          className="glow-text font-display text-sm text-primary sm:text-base" data-testid="phase">{PHASE_LABEL[phase]}</motion.p>
      </AnimatePresence>
      <p className="mx-auto mt-2 line-clamp-2 min-h-[3rem] max-w-xl px-4 text-lg text-ink/90">
        {interim ? <span className="italic text-primary">{interim}</span> : last?.text ?? "Tap the core or say “Hey Jarvis”."}
      </p>
    </div>
  );
}
