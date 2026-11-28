"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { AnimatePresence, motion } from "framer-motion";
import { useEffect, useState, type ReactNode } from "react";
import { useJarvis } from "@/jarvis/JarvisProvider";
import { PAGE_PATHS } from "@/lib/tools";
import { BootScreen, ParticleField } from "./Visuals";
import { Btn, Dot, Icon } from "./ui";
import { Orb } from "./Orb";

const NAV = [
  { href: "/", label: "Core", icon: "core" },
  { href: "/chat", label: "Chat", icon: "chat" },
  { href: "/commands", label: "Commands", icon: "commands" },
  { href: "/vision", label: "Vision", icon: "vision" },
  { href: "/memory", label: "Memory", icon: "memory" },
  { href: "/tools", label: "Tools", icon: "tools" },
  { href: "/contact", label: "Contact", icon: "contact" },
  { href: "/settings", label: "Settings", icon: "settings" },
];

export const STATUS_LABEL = { idle: "Standing by", listening: "Listening", thinking: "Thinking", speaking: "Speaking", executing: "Executing command" } as const;

function useOnline() {
  const [on, setOn] = useState(true);
  useEffect(() => {
    setOn(navigator.onLine);
    const a = () => setOn(true), b = () => setOn(false);
    addEventListener("online", a); addEventListener("offline", b);
    return () => { removeEventListener("online", a); removeEventListener("offline", b); };
  }, []);
  return on;
}

export function Shell({ children }: { children: ReactNode }) {
  const j = useJarvis();
  const path = usePathname();
  const online = useOnline();
  const isHome = path === "/";

  return (
    <div className="flex h-dvh overflow-hidden">
      <ParticleField density={j.settings.particles} />
      <BootScreen />

      {/* Sidebar (desktop) */}
      <nav className="hidden w-[86px] shrink-0 flex-col items-center gap-1 border-r border-accent/15 bg-black/30 py-5 backdrop-blur md:flex" aria-label="Main">
        <Link href="/" className="mb-5 font-hud text-[11px] font-bold tracking-[0.3em] text-accent">JARVIS</Link>
        {NAV.map((n) => {
          const active = path === n.href;
          return (
            <Link key={n.href} href={n.href} aria-current={active ? "page" : undefined}
              className={`group flex w-[70px] flex-col items-center gap-1 rounded-xl py-2.5 text-[11px] transition ${active ? "bg-accent/15 text-accent" : "text-muted hover:bg-white/5 hover:text-ink"}`}>
              <Icon name={n.icon} className="h-5 w-5" />
              {n.label}
            </Link>
          );
        })}
      </nav>

      <div className="flex min-w-0 flex-1 flex-col">
        {/* Top status bar */}
        <header className="flex items-center gap-3 border-b border-accent/15 bg-black/30 px-4 py-2.5 backdrop-blur">
          <Link href="/" className="font-hud text-sm font-bold tracking-[0.35em] text-accent md:hidden">J.A.R.V.I.S</Link>
          <div className="hidden items-center gap-2 font-hud text-xs tracking-[0.25em] text-accent md:flex">
            <span className={`h-2 w-2 rounded-full bg-accent ${j.status !== "idle" ? "animate-ping" : ""}`} />
            {STATUS_LABEL[j.status].toUpperCase()}
          </div>
          <div className="ml-auto flex flex-wrap items-center justify-end gap-x-4 gap-y-1 text-xs text-muted">
            <span className="flex items-center gap-1.5"><Dot ok={online} /> {online ? "Online" : "Offline"}</span>
            <span className="flex items-center gap-1.5"><Dot ok={!!j.apiStatus?.geminiConfigured} warn={j.apiStatus === null} /> Gemini</span>
            <span className="hidden items-center gap-1.5 sm:flex"><Dot ok={j.micPermission === "granted"} warn={j.micPermission !== "denied"} /> Mic</span>
            {j.screenStream && <span className="flex items-center gap-1.5 text-amber-300"><Dot ok={false} warn /> Sharing screen</span>}
          </div>
          <button onClick={j.emergencyStop} title="Emergency stop: mic, speech, screen sharing, actions"
            className="ml-2 inline-flex min-h-[36px] items-center gap-1.5 rounded-lg border border-red-500/60 px-2.5 text-xs font-semibold text-red-300 hover:bg-red-500/15">
            <Icon name="power" className="h-4 w-4" /> <span className="hidden sm:inline">STOP</span>
          </button>
        </header>

        <main id="main-scroll" className="relative min-h-0 flex-1 overflow-y-auto pb-28 md:pb-6">
          <AnimatePresence mode="wait">
            <motion.div key={path} initial={{ opacity: 0, y: 10 }} animate={{ opacity: 1, y: 0 }} exit={{ opacity: 0, y: -10 }} transition={{ duration: 0.25 }}>
              {children}
            </motion.div>
          </AnimatePresence>
        </main>

        {/* Bottom nav (mobile) */}
        <nav className="fixed inset-x-0 bottom-0 z-30 flex justify-around border-t border-accent/20 bg-black/80 px-1 pb-[max(6px,env(safe-area-inset-bottom))] pt-1.5 backdrop-blur md:hidden" aria-label="Main">
          {NAV.filter((n) => ["/", "/chat", "/vision", "/tools", "/settings"].includes(n.href)).map((n) => (
            <Link key={n.href} href={n.href} className={`flex min-w-[56px] flex-col items-center gap-0.5 rounded-lg py-1 text-[10px] ${path === n.href ? "text-accent" : "text-muted"}`}>
              <Icon name={n.icon} className="h-5 w-5" />{n.label}
            </Link>
          ))}
          <MoreMenu />
        </nav>
      </div>

      {/* Floating mini-core + mic on every page except the core page */}
      {!isHome && <FloatingMic />}
      <ConfirmDialog />
      <SearchOverlay />
      <TimerToasts />
    </div>
  );
}

function MoreMenu() {
  const [open, setOpen] = useState(false);
  const path = usePathname();
  useEffect(() => setOpen(false), [path]);
  return (
    <div className="relative">
      <button onClick={() => setOpen((o) => !o)} className="flex min-w-[56px] flex-col items-center gap-0.5 py-1 text-[10px] text-muted" aria-expanded={open}>
        <Icon name="commands" className="h-5 w-5" />More
      </button>
      {open && (
        <div className="glass absolute bottom-14 right-0 w-44 rounded-xl p-1.5">
          {NAV.filter((n) => ["/commands", "/memory", "/contact"].includes(n.href)).map((n) => (
            <Link key={n.href} href={n.href} className="flex items-center gap-2 rounded-lg px-3 py-2.5 text-sm text-ink hover:bg-accent/10"><Icon name={n.icon} className="h-4 w-4" />{n.label}</Link>
          ))}
        </div>
      )}
    </div>
  );
}

function FloatingMic() {
  const j = useJarvis();
  const live = j.status !== "idle";
  return (
    <div className="fixed bottom-24 right-4 z-40 flex items-center gap-2 md:bottom-6 md:right-6" data-no-snapshot="true">
      <AnimatePresence>
        {(j.partial || j.streaming) && (
          <motion.div initial={{ opacity: 0, x: 10 }} animate={{ opacity: 1, x: 0 }} exit={{ opacity: 0 }}
            className="glass hidden max-w-xs rounded-xl px-3 py-2 text-sm text-ink sm:block">
            <span className="line-clamp-3">{j.partial || j.streaming}</span>
          </motion.div>
        )}
      </AnimatePresence>
      <button onClick={j.toggleMic} aria-label={live ? "Stop" : "Talk to JARVIS"}
        className="relative h-16 w-16 rounded-full border border-accent/50 bg-black/70 shadow-[0_0_30px_rgb(var(--accent)/0.4)] backdrop-blur">
        <div className="pointer-events-none absolute inset-[-10px]"><Orb status={j.status} levelRef={j.levelRef} size={84} /></div>
        <span className="relative z-10 flex items-center justify-center text-white">
          <Icon name={j.status === "speaking" || j.status === "thinking" ? "stop" : "mic"} className="h-6 w-6 drop-shadow" />
        </span>
      </button>
    </div>
  );
}

function ConfirmDialog() {
  const { pending, answerPending } = useJarvis();
  return (
    <AnimatePresence>
      {pending && (
        <motion.div className="fixed inset-0 z-[90] flex items-center justify-center bg-black/70 p-4 backdrop-blur-sm" initial={{ opacity: 0 }} animate={{ opacity: 1 }} exit={{ opacity: 0 }} role="dialog" aria-modal="true" aria-labelledby="confirm-title">
          <motion.div className="glass w-full max-w-md rounded-2xl p-6" initial={{ scale: 0.92, y: 10 }} animate={{ scale: 1, y: 0 }}>
            <p className="font-hud text-xs tracking-[0.3em] text-amber-300">CONFIRMATION REQUIRED</p>
            <h2 id="confirm-title" className="mt-3 text-lg leading-snug text-ink">{pending.prompt}</h2>
            <p className="mt-2 text-sm text-muted">You can also say “yes” or “no”.</p>
            <div className="mt-6 flex justify-end gap-3">
              <Btn onClick={() => answerPending(false)}>Cancel</Btn>
              <Btn variant="primary" onClick={() => answerPending(true)}>Yes, continue</Btn>
            </div>
          </motion.div>
        </motion.div>
      )}
    </AnimatePresence>
  );
}

function SearchOverlay() {
  const { searchResults, closeSearch } = useJarvis();
  return (
    <AnimatePresence>
      {searchResults && (
        <motion.div className="glass fixed left-1/2 top-16 z-50 w-[min(94vw,560px)] -translate-x-1/2 rounded-2xl p-4" initial={{ opacity: 0, y: -10 }} animate={{ opacity: 1, y: 0 }} exit={{ opacity: 0, y: -10 }}>
          <div className="mb-2 flex items-center gap-2">
            <Icon name="search" className="h-4 w-4 text-accent" />
            <p className="flex-1 text-sm text-ink">Results for “{searchResults.query}”</p>
            <button onClick={closeSearch} aria-label="Close search" className="rounded p-1 text-muted hover:text-ink"><Icon name="x" className="h-4 w-4" /></button>
          </div>
          {searchResults.results.length === 0 && <p className="text-sm text-muted">Nothing on this site matches.</p>}
          <ul className="space-y-1">
            {searchResults.results.map((r) => (
              <li key={r.title}>
                <Link href={PAGE_PATHS[r.page] + (r.section ? `#${r.section}` : "")} onClick={closeSearch} className="block rounded-lg px-3 py-2 hover:bg-accent/10">
                  <span className="text-sm font-medium text-accent">{r.title}</span>
                  <span className="block text-xs text-muted">{r.text}</span>
                </Link>
              </li>
            ))}
          </ul>
        </motion.div>
      )}
    </AnimatePresence>
  );
}

function TimerToasts() {
  const { timers, cancelTimer } = useJarvis();
  const [, tick] = useState(0);
  useEffect(() => { const i = setInterval(() => tick((x) => x + 1), 1000); return () => clearInterval(i); }, []);
  const path = usePathname();
  const active = timers.filter((t) => !t.done || Date.now() - t.endsAt < 8000);
  if (path === "/tools" || !active.length) return null;
  return (
    <div className="fixed left-4 top-16 z-40 space-y-2">
      {active.map((t) => {
        const left = Math.max(0, Math.round((t.endsAt - Date.now()) / 1000));
        return (
          <div key={t.id} className={`glass flex items-center gap-3 rounded-xl px-3 py-2 text-sm ${t.done ? "text-amber-300" : "text-ink"}`}>
            <span className="font-hud tabular-nums">{t.done ? "DONE" : `${Math.floor(left / 60)}:${String(left % 60).padStart(2, "0")}`}</span>
            <span className="text-muted">{t.label}</span>
            <button onClick={() => cancelTimer(t.id)} aria-label="Dismiss timer" className="text-muted hover:text-ink"><Icon name="x" className="h-4 w-4" /></button>
          </div>
        );
      })}
    </div>
  );
}
