"use client";

import { AnimatePresence, motion } from "framer-motion";
import { useState } from "react";
import { ask, interrupt, startListening, stopListening } from "@/agent/agent";
import { useJarvis, type Message } from "@/state/store";
import { MicIcon, PHASE_LABEL } from "./Command";

const NONE: Message[] = [];

/** JARVIS stays reachable on every page: live state, latest reply, mic and a quick input. */
export function Dock() {
  const page = useJarvis((s) => s.page);
  const phase = useJarvis((s) => s.phase);
  const listening = useJarvis((s) => s.listeningActive);
  const interim = useJarvis((s) => s.interim);
  const messages = useJarvis((s) => s.sessions.find((x) => x.id === s.currentId)?.messages ?? NONE);
  const [open, setOpen] = useState(true);
  const [text, setText] = useState("");
  if (page === "command") return null;
  const last = [...messages].reverse().find((m) => m.role === "jarvis" || m.role === "system");
  const busy = phase === "thinking" || phase === "processing" || phase === "speaking";
  const color = phase === "thinking" ? "var(--c-accent)" : phase === "processing" ? "var(--c-warm)" : "var(--c-primary)";

  return (
    <div className="fixed bottom-[78px] right-3 z-30 w-[min(92vw,360px)] lg:bottom-5 lg:right-5" data-testid="dock">
      <AnimatePresence>
        {open && (
          <motion.div initial={{ opacity: 0, y: 12 }} animate={{ opacity: 1, y: 0 }} exit={{ opacity: 0, y: 12 }} className="hud-panel mb-2 p-3">
            <p className="hud-label">{PHASE_LABEL[phase]}</p>
            <p className="mt-1 line-clamp-4 text-[15px] leading-snug" data-testid="dock-reply" data-role={last?.role}>
              {interim ? <span className="italic text-primary">{interim}…</span> : last?.text ?? "Ask me anything, or tell me what to do on this page."}
            </p>
            <form className="mt-2 flex gap-2" onSubmit={(e) => { e.preventDefault(); if (text.trim()) { void ask(text.trim(), { typed: true }); setText(""); } }}>
              <input className="field !py-1.5 text-sm" value={text} onChange={(e) => setText(e.target.value)} placeholder="Ask JARVIS…" aria-label="Ask JARVIS" data-testid="dock-input" />
              <button className="btn-hud !px-3" aria-label="Send">↵</button>
            </form>
          </motion.div>
        )}
      </AnimatePresence>
      <div className="flex justify-end gap-2">
        <button className="btn-hud !px-3 !py-2" onClick={() => setOpen((o) => !o)} aria-expanded={open} aria-label={open ? "Collapse JARVIS panel" : "Expand JARVIS panel"}>{open ? "–" : "JARVIS"}</button>
        <button
          aria-label={busy ? "Stop JARVIS" : listening ? "Stop listening" : "Talk to JARVIS"}
          data-testid="dock-mic"
          onClick={() => (busy ? interrupt("dock") : listening ? stopListening() : void startListening())}
          className="relative grid h-12 w-12 place-items-center rounded-full border-2 bg-bg/80 backdrop-blur"
          style={{ borderColor: color, color, boxShadow: `0 0 ${busy || listening ? 28 : 12}px ${color}` }}
        >
          {(busy || listening) && <span className="absolute inset-0 animate-ping rounded-full border" style={{ borderColor: color }} />}
          {busy ? <span className="h-3.5 w-3.5 rounded-sm bg-current" /> : <MicIcon className="h-5 w-5" />}
        </button>
      </div>
    </div>
  );
}
