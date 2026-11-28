"use client";

import { AnimatePresence, motion } from "framer-motion";
import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { useEffect, useState, type ReactNode } from "react";
import { interrupt, wireSpeakingState } from "@/agent/agent";
import { formatDuration, setNavigator } from "@/agent/executor";
import { speaker } from "@/agent/voice";
import { searchSite } from "@/lib/siteIndex";
import { PAGES, type PageId } from "@/lib/tools";
import { useJarvis, jarvis } from "@/state/store";
import { BootSequence, ParticleField } from "./Effects";
import { PHASE_LABEL } from "./Command";
import { Dock } from "./Dock";

const NAV: { id: PageId; short: string; icon: ReactNode }[] = [
  { id: "command", short: "Core", icon: <path d="M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18Zm0 5a4 4 0 1 1 0 8 4 4 0 0 1 0-8Z" /> },
  { id: "vision", short: "Vision", icon: <path d="M2 12s3.6-6.5 10-6.5S22 12 22 12s-3.6 6.5-10 6.5S2 12 2 12Zm10-3a3 3 0 1 0 0 6 3 3 0 0 0 0-6Z" /> },
  { id: "tools", short: "Tools", icon: <path d="M4 20l6-6m4-10a6 6 0 0 0-5.6 8.2L3 17.6 6.4 21l5.4-5.4A6 6 0 1 0 14 4Z" /> },
  { id: "memory", short: "Memory", icon: <path d="M6 3h12v18H6zM9 7h6M9 11h6M9 15h4" /> },
  { id: "activity", short: "Activity", icon: <path d="M3 12h4l3-8 4 16 3-8h4" /> },
  { id: "knowledge", short: "Docs", icon: <path d="M4 4h7a3 3 0 0 1 3 3v13a3 3 0 0 0-3-3H4zM20 4h-5a3 3 0 0 0-3 3" /> },
  { id: "settings", short: "Settings", icon: <path d="M12 9a3 3 0 1 0 0 6 3 3 0 0 0 0-6Zm8 3-2-.6-.6-1.5 1-1.8-1.5-1.5-1.8 1-1.5-.6L13 4h-2l-.6 2-1.5.6-1.8-1-1.5 1.5 1 1.8L6 10.4 4 11v2l2 .6.6 1.5-1 1.8 1.5 1.5 1.8-1 1.5.6.6 2h2l.6-2 1.5-.6 1.8 1 1.5-1.5-1-1.8.6-1.5 2-.6z" /> },
];

const pathToPage = (path: string): PageId => (Object.keys(PAGES) as PageId[]).find((p) => PAGES[p].path === path) ?? "command";

/** Connects the agent to Next.js routing, server status, theme and keyboard shortcuts. */
function AgentBridge() {
  const router = useRouter();
  const pathname = usePathname();
  const theme = useJarvis((s) => s.settings.theme);
  const set = useJarvis((s) => s.set);

  useEffect(() => { setNavigator((p) => router.push(p)); }, [router]);
  useEffect(() => { set({ page: pathToPage(pathname) }); }, [pathname, set]);
  useEffect(() => { document.documentElement.dataset.theme = theme; }, [theme]);
  useEffect(() => wireSpeakingState(), []);

  useEffect(() => {
    let alive = true;
    const check = async () => {
      try {
        const r = await fetch("/api/status", { cache: "no-store" });
        const j = await r.json();
        if (alive) jarvis().set({ status: { reachable: true, configured: !!j.configured, accessCodeRequired: !!j.accessCodeRequired, defaultModel: j.defaultModel ?? "", checked: true } });
      } catch {
        if (alive) jarvis().set({ status: { ...jarvis().status, reachable: false, checked: true } });
      }
    };
    void check();
    const iv = setInterval(check, 60_000);
    navigator.permissions?.query({ name: "microphone" as PermissionName }).then((p) => {
      jarvis().set({ micPermission: p.state as "granted" | "denied" | "prompt" });
      p.onchange = () => jarvis().set({ micPermission: p.state as "granted" | "denied" | "prompt" });
    }).catch(() => {});
    return () => { alive = false; clearInterval(iv); };
  }, []);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") { interrupt("Esc"); jarvis().set({ search: null }); }
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === "k") { e.preventDefault(); jarvis().set({ search: { query: "", results: [] } }); }
    };
    // Browsers stop the microphone when the tab is hidden; reflect that honestly.
    const onVis = () => { if (document.hidden) speaker.cancel(); };
    window.addEventListener("keydown", onKey);
    document.addEventListener("visibilitychange", onVis);
    return () => { window.removeEventListener("keydown", onKey); document.removeEventListener("visibilitychange", onVis); };
  }, []);
  return null;
}

/** Runs the countdown on every page and announces it when finished. */
function TimerService() {
  const timer = useJarvis((s) => s.timer);
  useEffect(() => {
    if (!timer?.endsAt || timer.done) return;
    const iv = setInterval(() => {
      const t = jarvis().timer;
      if (!t?.endsAt) return;
      const remaining = Math.max(0, Math.ceil((t.endsAt - Date.now()) / 1000));
      if (remaining === 0) {
        jarvis().set({ timer: { ...t, remainingSec: 0, done: true, endsAt: null } });
        beep();
        const msg = `${t.label} finished: ${formatDuration(t.durationSec)} is up.`;
        jarvis().notify(msg, "ok");
        jarvis().log({ kind: "tool", title: "Timer finished", detail: t.label, ok: true });
        if (jarvis().settings.speakReplies) void speaker.speak(msg);
      } else if (remaining !== t.remainingSec) jarvis().set({ timer: { ...t, remainingSec: remaining } });
    }, 250);
    return () => clearInterval(iv);
  }, [timer?.endsAt, timer?.done]);
  return null;
}

/** A short alarm chime made with the Web Audio API. */
export function beep() {
  try {
    const Ctx = window.AudioContext ?? (window as unknown as { webkitAudioContext: typeof AudioContext }).webkitAudioContext;
    const ctx = new Ctx();
    [0, 0.35, 0.7].forEach((t, i) => {
      const o = ctx.createOscillator(), g = ctx.createGain();
      o.type = "sine";
      o.frequency.value = i === 2 ? 1320 : 880;
      g.gain.setValueAtTime(0.0001, ctx.currentTime + t);
      g.gain.exponentialRampToValueAtTime(0.3, ctx.currentTime + t + 0.02);
      g.gain.exponentialRampToValueAtTime(0.0001, ctx.currentTime + t + 0.3);
      o.connect(g).connect(ctx.destination);
      o.start(ctx.currentTime + t);
      o.stop(ctx.currentTime + t + 0.32);
    });
    setTimeout(() => ctx.close(), 1500);
  } catch { /* audio unavailable */ }
}

function ConfirmDialog() {
  const c = useJarvis((s) => s.confirmation);
  return (
    <AnimatePresence>
      {c && (
        <motion.div className="fixed inset-0 z-50 grid place-items-center bg-black/60 p-4 backdrop-blur-sm" initial={{ opacity: 0 }} animate={{ opacity: 1 }} exit={{ opacity: 0 }}>
          <motion.div role="dialog" aria-modal="true" aria-labelledby="confirm-title" data-testid="confirm-dialog" className="hud-panel w-full max-w-md p-6"
            initial={{ scale: 0.9, y: 20 }} animate={{ scale: 1, y: 0 }} exit={{ scale: 0.95, opacity: 0 }}>
            <p className="hud-label text-warm">Confirmation required</p>
            <h2 id="confirm-title" className="mt-2 font-display text-lg tracking-wide text-ink">{c.title}</h2>
            <p className="mt-2 text-dim">{c.prompt}</p>
            {c.detail && <pre className="mt-3 max-h-48 overflow-auto whitespace-pre-wrap rounded-xl border border-primary/20 bg-black/40 p-3 font-mono text-xs text-ink">{c.detail}</pre>}
            <div className="mt-5 flex justify-end gap-3">
              <button className="btn-hud" onClick={() => c.resolve(false)} data-testid="confirm-no">No, cancel</button>
              <button className="btn-hud btn-solid" onClick={() => c.resolve(true)} data-testid="confirm-yes" autoFocus>Yes, do it</button>
            </div>
            <p className="mt-3 text-center font-mono text-[10px] tracking-widest text-dim">YOU CAN ALSO SAY “YES” OR “NO”</p>
          </motion.div>
        </motion.div>
      )}
    </AnimatePresence>
  );
}

function SearchOverlay() {
  const search = useJarvis((s) => s.search);
  const set = useJarvis((s) => s.set);
  const router = useRouter();
  const [q, setQ] = useState("");
  useEffect(() => { setQ(search?.query ?? ""); }, [search?.query]);
  if (!search) return null;
  const results = q === search.query && search.results.length ? search.results : searchSite(q);
  return (
    <div className="fixed inset-0 z-40 bg-black/60 p-4 pt-[12vh] backdrop-blur-sm" onClick={() => set({ search: null })}>
      <div role="dialog" aria-label="Search the site" data-testid="search-overlay" className="hud-panel mx-auto max-w-xl p-4" onClick={(e) => e.stopPropagation()}>
        <input autoFocus value={q} onChange={(e) => setQ(e.target.value)} placeholder="Search JARVIS pages and docs…" className="field" aria-label="Search query" />
        <ul className="mt-3 space-y-2">
          {q && results.length === 0 && <li className="text-dim">No matches.</li>}
          {results.map((r) => (
            <li key={r.title}>
              <button className="w-full rounded-xl border border-primary/15 p-3 text-left transition hover:border-primary/60" onClick={() => {
                set({ search: null, highlight: r.section ?? null });
                router.push(PAGES[r.page].path);
                if (r.section) setTimeout(() => document.querySelector(`[data-section="${r.section}"]`)?.scrollIntoView({ behavior: "smooth", block: "center" }), 400);
                setTimeout(() => jarvis().set({ highlight: null }), 2600);
              }}>
                <span className="block font-semibold text-primary">{r.title}</span>
                <span className="block text-sm text-dim">{r.snippet}…</span>
              </button>
            </li>
          ))}
        </ul>
        <p className="mt-3 font-mono text-[10px] tracking-widest text-dim">ESC TO CLOSE · ⌘/CTRL + K TO OPEN</p>
      </div>
    </div>
  );
}

function Toast() {
  const toast = useJarvis((s) => s.toast);
  const set = useJarvis((s) => s.set);
  useEffect(() => {
    if (!toast) return;
    const t = setTimeout(() => set({ toast: null }), 6000);
    return () => clearTimeout(t);
  }, [toast, set]);
  return (
    <AnimatePresence>
      {toast && (
        <motion.div key={toast.id} role="status" data-testid="toast" initial={{ opacity: 0, y: 30 }} animate={{ opacity: 1, y: 0 }} exit={{ opacity: 0, y: 20 }}
          className={`fixed bottom-24 left-1/2 z-50 w-[min(92vw,480px)] -translate-x-1/2 rounded-2xl border px-4 py-3 text-center backdrop-blur-md lg:bottom-6 ${toast.tone === "warn" ? "border-warm/60 bg-warm/15 text-warm" : toast.tone === "ok" ? "border-ok/60 bg-ok/10 text-ok" : "border-primary/50 bg-primary/10 text-ink"}`}
          onClick={() => set({ toast: null })}>
          {toast.text}
        </motion.div>
      )}
    </AnimatePresence>
  );
}

function TopBar() {
  const phase = useJarvis((s) => s.phase);
  const status = useJarvis((s) => s.status);
  const page = useJarvis((s) => s.page);
  const timer = useJarvis((s) => s.timer);
  const set = useJarvis((s) => s.set);
  const [clock, setClock] = useState("");
  useEffect(() => {
    const tick = () => setClock(new Date().toLocaleTimeString([], { hour: "2-digit", minute: "2-digit", second: "2-digit" }));
    tick();
    const iv = setInterval(tick, 1000);
    return () => clearInterval(iv);
  }, []);
  const link = !status.checked ? ["SYNC", "text-dim"] : status.configured ? ["GEMINI LINK", "text-ok"] : status.reachable ? ["NO AI KEY", "text-warm"] : ["OFFLINE", "text-bad"];
  return (
    <header className="sticky top-0 z-40 flex items-center gap-3 border-b border-primary/10 bg-bg/60 px-4 py-2.5 backdrop-blur-md lg:pl-[104px] lg:pr-6">
      <Link href="/" className="font-display text-sm tracking-[0.4em] text-primary glow-text">J.A.R.V.I.S</Link>
      <span className="hidden font-mono text-[10px] tracking-[0.25em] text-dim sm:inline">{"// "}{PAGES[page].title.toUpperCase()}</span>
      <div className="ml-auto flex items-center gap-3 font-mono text-[10.5px] tracking-[0.18em]">
        {timer && !timer.done && <Link href="/tools" className="text-warm" data-testid="timer-chip">⏱ {Math.floor(timer.remainingSec / 60)}:{String(timer.remainingSec % 60).padStart(2, "0")}</Link>}
        <span className={`hidden items-center gap-1.5 sm:flex ${link[1]}`} data-testid="link-status"><span className="h-1.5 w-1.5 rounded-full bg-current shadow-[0_0_6px_currentColor]" />{link[0]}</span>
        <span className="text-primary" data-testid="topbar-phase">{PHASE_LABEL[phase]}</span>
        <span className="hidden text-dim md:inline">{clock}</span>
        <button onClick={() => set({ search: { query: "", results: [] } })} className="rounded-full border border-primary/30 px-2.5 py-1 text-dim hover:text-primary" aria-label="Search the site">⌘K</button>
      </div>
    </header>
  );
}

function Nav() {
  const page = useJarvis((s) => s.page);
  return (
    <>
      <nav aria-label="Main" className="fixed inset-y-0 left-0 z-30 hidden w-[84px] flex-col items-center gap-2 border-r border-primary/10 bg-bg/50 pt-20 backdrop-blur-md lg:flex">
        {NAV.map((n) => (
          <Link key={n.id} href={PAGES[n.id].path} aria-label={PAGES[n.id].title} aria-current={page === n.id ? "page" : undefined}
            className={`group flex w-16 flex-col items-center gap-1 rounded-2xl py-2.5 transition ${page === n.id ? "bg-primary/15 text-primary shadow-[0_0_20px_rgb(var(--c-glow)/0.25)]" : "text-dim hover:text-ink"}`}>
            <svg viewBox="0 0 24 24" className="h-5 w-5" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinejoin="round" strokeLinecap="round" aria-hidden>{n.icon}</svg>
            <span className="font-mono text-[9px] uppercase tracking-[0.15em]">{n.short}</span>
          </Link>
        ))}
      </nav>
      <nav aria-label="Main" className="fixed inset-x-0 bottom-0 z-30 flex justify-around border-t border-primary/15 bg-bg/80 px-1 pb-[max(env(safe-area-inset-bottom),6px)] pt-1.5 backdrop-blur-md lg:hidden">
        {NAV.map((n) => (
          <Link key={n.id} href={PAGES[n.id].path} aria-label={PAGES[n.id].title} aria-current={page === n.id ? "page" : undefined}
            className={`flex min-w-0 flex-1 flex-col items-center gap-0.5 rounded-xl py-1 ${page === n.id ? "text-primary" : "text-dim"}`}>
            <svg viewBox="0 0 24 24" className="h-5 w-5" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinejoin="round" strokeLinecap="round" aria-hidden>{n.icon}</svg>
            <span className="truncate font-mono text-[8.5px] uppercase tracking-wider">{n.short}</span>
          </Link>
        ))}
      </nav>
    </>
  );
}

export function Shell({ children }: { children: ReactNode }) {
  const [hydrated, setHydrated] = useState(false);
  useEffect(() => { void Promise.resolve(useJarvis.persist.rehydrate()).then(() => setHydrated(true)); }, []);
  return (
    <div className="scanlines">
      <ParticleField />
      <BootSequence />
      <AgentBridge />
      <TimerService />
      <TopBar />
      <Nav />
      <main className="px-3 pb-64 pt-4 sm:px-5 lg:pb-56 lg:pl-[104px] lg:pr-6" data-hydrated={hydrated ? "true" : "false"}>{children}</main>
      <Dock />
      <ConfirmDialog />
      <SearchOverlay />
      <Toast />
    </div>
  );
}
