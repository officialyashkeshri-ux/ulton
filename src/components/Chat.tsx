"use client";

import { useEffect, useRef, useState } from "react";
import { motion } from "framer-motion";
import { useJarvis } from "@/jarvis/JarvisProvider";
import { imageFileToJpeg } from "@/jarvis/media";
import { Markdown } from "./Markdown";
import { Icon, inputCls } from "./ui";

export function MessageList({ compact = false }: { compact?: boolean }) {
  const { messages, streaming, partial } = useJarvis();
  const end = useRef<HTMLDivElement>(null);
  const shown = compact ? messages.slice(-14) : messages;
  // Scroll only the nearest scrollable box (never the whole page, which would hide the core on mobile).
  useEffect(() => {
    let el: HTMLElement | null = end.current?.parentElement ?? null;
    while (el && !(el.scrollHeight > el.clientHeight && /(auto|scroll)/.test(getComputedStyle(el).overflowY))) el = el.parentElement;
    if (el && el.id !== "main-scroll") el.scrollTop = el.scrollHeight;
    else if (el && !compact) el.scrollTop = el.scrollHeight;
  }, [shown.length, streaming, partial, compact]);

  if (!shown.length && !streaming && !partial) {
    return <p className="py-8 text-center text-sm text-muted">No messages yet. Say “Hey Jarvis” or type below.</p>;
  }
  return (
    <div className="space-y-2.5">
      {shown.map((m) => {
        if (m.role === "action") {
          return (
            <div key={m.id} className={`flex items-start gap-2 font-mono text-[11px] uppercase tracking-wider ${m.ok === false ? "text-amber-300" : "text-emerald-300"}`}>
              <span>{m.ok === false ? "✗" : "▸"}</span>
              <span className="flex-1">{m.text}
                {m.image && <img src={m.image} alt="Captured screen" className="mt-1.5 max-h-28 rounded-lg border border-accent/30 normal-case" />}
              </span>
            </div>
          );
        }
        if (m.role === "system") return <p key={m.id} className={`text-center text-xs ${m.ok === false ? "text-amber-300" : "text-muted"}`}>{m.text}</p>;
        const user = m.role === "user";
        return (
          <motion.div key={m.id} initial={{ opacity: 0, y: 6 }} animate={{ opacity: 1, y: 0 }} className={`flex ${user ? "justify-end" : ""}`}>
            <div className={`max-w-[88%] rounded-2xl px-3.5 py-2.5 text-[15px] leading-relaxed ${user ? "bg-accent2/25 text-ink" : "border border-accent/25 bg-black/40 text-ink"}`}>
              {m.image && <img src={m.image} alt="Attached" className="mb-2 max-h-40 rounded-lg" />}
              {user ? m.text : <Markdown text={m.text} />}
              {!user && !compact && (
                <button onClick={() => navigator.clipboard?.writeText(m.text).catch(() => {})} className="mt-1.5 flex items-center gap-1 text-[11px] text-muted hover:text-ink">
                  <Icon name="copy" className="h-3 w-3" /> Copy
                </button>
              )}
            </div>
          </motion.div>
        );
      })}
      {streaming && (
        <div className="flex"><div className="max-w-[88%] rounded-2xl border border-accent/40 bg-black/40 px-3.5 py-2.5 text-[15px] text-ink"><Markdown text={streaming} /><span className="ml-1 inline-block h-4 w-1.5 animate-pulse bg-accent align-middle" /></div></div>
      )}
      {partial && <div className="flex justify-end"><div className="max-w-[88%] rounded-2xl bg-accent2/15 px-3.5 py-2.5 text-[15px] italic text-ink/70">{partial}…</div></div>}
      <div ref={end} />
    </div>
  );
}

export function ChatInput({ allowImage = false, autoFocus = false }: { allowImage?: boolean; autoFocus?: boolean }) {
  const j = useJarvis();
  const [text, setText] = useState("");
  const [image, setImage] = useState<string | null>(null);
  const [err, setErr] = useState("");
  const fileRef = useRef<HTMLInputElement>(null);

  const send = () => {
    const t = text.trim() || (image ? "What's in this image?" : "");
    if (!t) return;
    j.sendText(t, { image: image ?? undefined });
    setText(""); setImage(null); setErr("");
  };

  return (
    <div>
      {image && (
        <div className="mb-2 flex items-center gap-2">
          <img src={`data:image/jpeg;base64,${image}`} alt="To send" className="h-12 rounded-md" />
          <button onClick={() => setImage(null)} className="text-xs text-muted hover:text-ink">Remove</button>
        </div>
      )}
      <form onSubmit={(e) => { e.preventDefault(); send(); }} className="flex items-center gap-2">
        {allowImage && (
          <>
            <input ref={fileRef} type="file" accept="image/png,image/jpeg,image/webp" className="hidden"
              onChange={async (e) => { const f = e.target.files?.[0]; e.target.value = ""; if (!f) return; try { setImage(await imageFileToJpeg(f)); setErr(""); } catch (x) { setErr((x as Error).message); } }} />
            <button type="button" onClick={() => fileRef.current?.click()} aria-label="Attach image" className="flex h-11 w-11 shrink-0 items-center justify-center rounded-xl border border-accent/30 text-muted hover:text-ink"><Icon name="image" /></button>
          </>
        )}
        <input value={text} onChange={(e) => setText(e.target.value)} autoFocus={autoFocus} placeholder="Message JARVIS…" className={inputCls} aria-label="Message JARVIS" />
        <button type="button" onClick={j.toggleMic} aria-label="Speak" className={`flex h-11 w-11 shrink-0 items-center justify-center rounded-xl border ${j.status === "listening" ? "border-emerald-400 text-emerald-300" : "border-accent/30 text-muted hover:text-ink"}`}><Icon name="mic" /></button>
        <button type="submit" aria-label="Send" className="flex h-11 w-11 shrink-0 items-center justify-center rounded-xl bg-accent text-black"><Icon name="send" /></button>
      </form>
      {err && <p className="mt-1 text-xs text-amber-300">{err}</p>}
    </div>
  );
}
