"use client";

import { motion } from "framer-motion";
import type { ReactNode } from "react";
import { useJarvis } from "@/jarvis/JarvisProvider";

export function Panel({ id, title, children, className = "", action }: { id?: string; title?: string; children: ReactNode; className?: string; action?: ReactNode }) {
  const { focusSection } = useJarvis();
  const focused = id && focusSection === id;
  return (
    <motion.section
      id={id}
      initial={{ opacity: 0, y: 14 }}
      animate={{ opacity: 1, y: 0 }}
      transition={{ duration: 0.35 }}
      className={`glass relative rounded-2xl p-4 sm:p-5 transition-shadow ${focused ? "ring-2 ring-accent shadow-[0_0_40px_rgb(var(--accent)/0.45)]" : ""} ${className}`}
    >
      {(title || action) && (
        <div className="mb-3 flex items-center justify-between gap-3">
          {title && <h2 className="font-hud text-sm font-semibold tracking-[0.18em] text-accent">{title}</h2>}
          {action}
        </div>
      )}
      {children}
    </motion.section>
  );
}

export function Btn({ children, onClick, variant = "ghost", className = "", disabled, type = "button", title }: { children: ReactNode; onClick?: () => void; variant?: "primary" | "ghost" | "danger"; className?: string; disabled?: boolean; type?: "button" | "submit"; title?: string }) {
  const styles = {
    primary: "bg-accent text-black hover:brightness-110 shadow-[0_0_24px_rgb(var(--accent)/0.45)]",
    ghost: "border border-accent/40 text-ink hover:bg-accent/10",
    danger: "border border-red-500/60 text-red-300 hover:bg-red-500/15",
  }[variant];
  return (
    <button type={type} title={title} disabled={disabled} onClick={onClick}
      className={`inline-flex min-h-[44px] items-center justify-center gap-2 rounded-xl px-4 text-sm font-medium transition disabled:cursor-not-allowed disabled:opacity-40 focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-accent ${styles} ${className}`}>
      {children}
    </button>
  );
}

export function Toggle({ label, hint, checked, onChange }: { label: string; hint?: string; checked: boolean; onChange: (v: boolean) => void }) {
  return (
    <label className="flex cursor-pointer items-center justify-between gap-4 py-2">
      <span>
        <span className="block text-sm text-ink">{label}</span>
        {hint && <span className="block text-xs text-muted">{hint}</span>}
      </span>
      <button type="button" role="switch" aria-checked={checked} onClick={() => onChange(!checked)}
        className={`relative h-7 w-12 shrink-0 rounded-full transition ${checked ? "bg-accent" : "bg-white/15"}`}>
        <span className={`absolute top-1 h-5 w-5 rounded-full bg-white shadow transition-all ${checked ? "left-6" : "left-1"}`} />
      </button>
    </label>
  );
}

export function Dot({ ok, warn }: { ok: boolean; warn?: boolean }) {
  return <span className={`inline-block h-2.5 w-2.5 rounded-full ${ok ? "bg-emerald-400 shadow-[0_0_8px_#34d399]" : warn ? "bg-amber-400" : "bg-red-500"}`} />;
}

export const inputCls = "w-full rounded-xl border border-accent/25 bg-black/40 px-3 py-2.5 text-base text-ink placeholder:text-muted/70 outline-none focus:border-accent focus:shadow-[0_0_0_3px_rgb(var(--accent)/0.2)]";

/** Minimal inline icon set (no icon font needed). */
export function Icon({ name, className = "h-5 w-5" }: { name: string; className?: string }) {
  const p: Record<string, ReactNode> = {
    core: <><circle cx="12" cy="12" r="3" /><circle cx="12" cy="12" r="8" strokeDasharray="4 3" /></>,
    chat: <path d="M4 5h16v11H8l-4 4z" />,
    commands: <><path d="M4 7h10M4 12h16M4 17h7" /><circle cx="18" cy="7" r="2" /></>,
    vision: <><path d="M2 12s4-7 10-7 10 7 10 7-4 7-10 7S2 12 2 12z" /><circle cx="12" cy="12" r="3" /></>,
    memory: <><rect x="6" y="6" width="12" height="12" rx="2" /><path d="M9 2v4M15 2v4M9 18v4M15 18v4M2 9h4M2 15h4M18 9h4M18 15h4" /></>,
    tools: <path d="M14.7 6.3a4 4 0 0 0-5.4 5.4L3 18l3 3 6.3-6.3a4 4 0 0 0 5.4-5.4l-2.5 2.5-2.5-2.5z" />,
    contact: <><rect x="3" y="5" width="18" height="14" rx="2" /><path d="m3 7 9 6 9-6" /></>,
    settings: <><circle cx="12" cy="12" r="3" /><path d="M12 2v3M12 19v3M4.2 4.2l2.1 2.1M17.7 17.7l2.1 2.1M2 12h3M19 12h3M4.2 19.8l2.1-2.1M17.7 6.3l2.1-2.1" /></>,
    mic: <><rect x="9" y="3" width="6" height="11" rx="3" /><path d="M5 11a7 7 0 0 0 14 0M12 18v3" /></>,
    stop: <rect x="6" y="6" width="12" height="12" rx="2" />,
    power: <><path d="M12 3v9" /><path d="M6.3 7a8 8 0 1 0 11.4 0" /></>,
    send: <path d="m4 12 16-8-6 16-2-6z" />,
    image: <><rect x="3" y="4" width="18" height="16" rx="2" /><circle cx="9" cy="10" r="2" /><path d="m21 17-5-5-8 8" /></>,
    trash: <path d="M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13" />,
    edit: <path d="M4 20h4L19 9l-4-4L4 16z" />,
    x: <path d="M6 6l12 12M18 6 6 18" />,
    search: <><circle cx="11" cy="11" r="6" /><path d="m20 20-4-4" /></>,
    copy: <><rect x="8" y="8" width="12" height="12" rx="2" /><path d="M16 8V4H4v12h4" /></>,
    plus: <path d="M12 5v14M5 12h14" />,
  };
  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" className={className} aria-hidden="true">
      {p[name] ?? p.core}
    </svg>
  );
}

import { useEffect as _useEffect, useState as _useState } from "react";
/** True after hydration — use for browser-only capability checks to avoid SSR mismatches. */
export function useMounted() {
  const [m, setM] = _useState(false);
  _useEffect(() => setM(true), []);
  return m;
}
