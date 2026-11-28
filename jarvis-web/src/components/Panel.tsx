"use client";

import type { ReactNode } from "react";
import { useJarvis } from "@/state/store";

/** Glass HUD panel. `section` makes it addressable by JARVIS ("open the timer") and highlightable. */
export function Panel({ section, title, right, children, className = "" }: { section?: string; title?: string; right?: ReactNode; children: ReactNode; className?: string }) {
  const highlight = useJarvis((s) => s.highlight);
  return (
    <section data-section={section} data-highlight={section && highlight === section ? "true" : undefined} className={`hud-panel min-w-0 p-4 sm:p-5 ${className}`} aria-label={title}>
      {(title || right) && (
        <header className="mb-3 flex items-center justify-between gap-3">
          {title && <h2 className="hud-label flex items-center gap-2"><span className="inline-block h-1.5 w-1.5 rounded-full bg-primary shadow-[0_0_8px_var(--c-primary)]" />{title}</h2>}
          {right}
        </header>
      )}
      {children}
    </section>
  );
}

export function Toggle({ label, hint, checked, onChange, testId }: { label: string; hint?: string; checked: boolean; onChange: (v: boolean) => void; testId?: string }) {
  return (
    <label className="flex cursor-pointer items-start justify-between gap-4 py-2">
      <span>
        <span className="block font-semibold text-ink">{label}</span>
        {hint && <span className="block text-sm text-dim">{hint}</span>}
      </span>
      <button type="button" role="switch" aria-checked={checked} aria-label={label} data-testid={testId} onClick={() => onChange(!checked)}
        className={`relative mt-1 h-6 w-11 shrink-0 rounded-full border transition ${checked ? "border-primary bg-primary/70" : "border-primary/30 bg-black/40"}`}>
        <span className={`absolute top-0.5 h-[18px] w-[18px] rounded-full bg-ink shadow transition-all ${checked ? "left-[22px]" : "left-0.5"}`} />
      </button>
    </label>
  );
}

export function Chip({ active, children, onClick, testId }: { active?: boolean; children: ReactNode; onClick: () => void; testId?: string }) {
  return (
    <button type="button" onClick={onClick} data-testid={testId} aria-pressed={active}
      className={`rounded-full border px-3 py-1 font-mono text-[11px] uppercase tracking-[0.14em] transition ${active ? "border-primary bg-primary/20 text-primary shadow-[0_0_16px_rgb(var(--c-glow)/0.35)]" : "border-primary/25 text-dim hover:text-ink"}`}>
      {children}
    </button>
  );
}
