"use client";

import { useState } from "react";
import { formatDuration } from "@/agent/executor";
import { Panel } from "@/components/Panel";
import { calculate } from "@/lib/calc";
import { useJarvis } from "@/state/store";

export default function ToolsPage() {
  return (
    <div className="mx-auto grid max-w-6xl grid-cols-1 gap-4 lg:grid-cols-2">
      <TimerTool />
      <CalculatorTool />
      <NotesTool />
      <MissionForm />
    </div>
  );
}

function TimerTool() {
  const timer = useJarvis((s) => s.timer);
  const start = useJarvis((s) => s.startTimer);
  const stop = useJarvis((s) => s.stopTimer);
  const [min, setMin] = useState(5);
  const total = timer?.durationSec ?? 1;
  const pct = timer ? 1 - timer.remainingSec / total : 0;
  return (
    <Panel title="Timer" section="timer">
      <div className="flex items-center gap-5">
        <svg viewBox="0 0 100 100" className="h-32 w-32 shrink-0 -rotate-90" aria-hidden>
          <circle cx="50" cy="50" r="44" fill="none" stroke="rgb(var(--c-glow) / 0.15)" strokeWidth="6" />
          <circle cx="50" cy="50" r="44" fill="none" stroke="var(--c-primary)" strokeWidth="6" strokeLinecap="round" strokeDasharray={276.5} strokeDashoffset={276.5 * (1 - pct)} style={{ transition: "stroke-dashoffset 0.3s" }} />
        </svg>
        <div>
          <p className="font-display text-4xl text-primary glow-text" data-testid="timer-display">
            {timer ? `${Math.floor(timer.remainingSec / 60)}:${String(timer.remainingSec % 60).padStart(2, "0")}` : "--:--"}
          </p>
          <p className="text-dim">{timer ? (timer.done ? `${timer.label} done` : `${timer.label} · ${formatDuration(timer.durationSec)}`) : "No timer running"}</p>
        </div>
      </div>
      <div className="mt-4 flex flex-wrap items-center gap-2">
        <input type="number" min={1} max={1440} value={min} onChange={(e) => setMin(Number(e.target.value))} className="field w-24" aria-label="Minutes" />
        <span className="text-dim">min</span>
        <button className="btn-hud btn-solid" onClick={() => start(Math.max(1, Math.min(1440, min || 1)) * 60, "Timer")}>Start</button>
        {timer && <button className="btn-hud" onClick={stop}>Stop</button>}
      </div>
    </Panel>
  );
}

function CalculatorTool() {
  const [expr, setExpr] = useState("");
  const [history, setHistory] = useState<string[]>([]);
  const [err, setErr] = useState("");
  const run = () => {
    try { const v = calculate(expr); setHistory((h) => [`${expr} = ${v}`, ...h].slice(0, 8)); setErr(""); }
    catch (e) { setErr((e as Error).message); }
  };
  return (
    <Panel title="Calculator" section="calculator">
      <form className="flex gap-2" onSubmit={(e) => { e.preventDefault(); run(); }}>
        <input className="field flex-1 font-mono" placeholder="(12.5*4)^2/3 + sqrt(81)" value={expr} onChange={(e) => setExpr(e.target.value)} aria-label="Expression" />
        <button className="btn-hud btn-solid">=</button>
      </form>
      {err && <p className="mt-2 text-sm text-bad">{err}</p>}
      <ul className="mt-3 space-y-1 font-mono text-sm">{history.map((h, i) => <li key={i} className={i ? "text-dim" : "text-primary"}>{h}</li>)}</ul>
    </Panel>
  );
}

function NotesTool() {
  const notes = useJarvis((s) => s.notes);
  const add = useJarvis((s) => s.addNote);
  const del = useJarvis((s) => s.deleteNote);
  const [t, setT] = useState("");
  return (
    <Panel title="Notes" section="notes">
      <form className="flex gap-2" onSubmit={(e) => { e.preventDefault(); if (t.trim()) { add(t); setT(""); } }}>
        <input className="field flex-1" placeholder="Write a note, or say “take a note…”" value={t} onChange={(e) => setT(e.target.value)} aria-label="New note" />
        <button className="btn-hud btn-solid">Add</button>
      </form>
      <ul className="mt-3 space-y-2" data-testid="notes">
        {notes.length === 0 && <li className="text-dim">No notes yet.</li>}
        {notes.map((n) => (
          <li key={n.id} className="flex items-start gap-2 rounded-xl border border-primary/15 bg-black/20 px-3 py-2">
            <p className="flex-1 whitespace-pre-wrap">{n.text}</p>
            <button className="font-mono text-[11px] text-dim hover:text-bad" onClick={() => del(n.id)} aria-label="Delete note">✕</button>
          </li>
        ))}
      </ul>
    </Panel>
  );
}

function MissionForm() {
  const d = useJarvis((s) => s.formDraft);
  const set = useJarvis((s) => s.set);
  const submit = useJarvis((s) => s.submitMission);
  const missions = useJarvis((s) => s.missions);
  const [msg, setMsg] = useState("");
  const upd = (k: keyof typeof d, v: string) => set({ formDraft: { ...d, [k]: v } });
  return (
    <Panel title="Mission Brief" section="mission_form" className="lg:col-span-2">
      <form className="grid gap-3 sm:grid-cols-2" data-testid="mission-form" onSubmit={(e) => {
        e.preventDefault();
        const m = submit();
        setMsg(m ? `Mission “${m.subject}” logged.` : "Name, subject and message are required.");
      }}>
        <label className="grid gap-1"><span className="hud-label !text-dim">Name</span><input id="mission-name" className="field" value={d.name} onChange={(e) => upd("name", e.target.value)} required /></label>
        <label className="grid gap-1"><span className="hud-label !text-dim">Email</span><input id="mission-email" type="email" className="field" value={d.email} onChange={(e) => upd("email", e.target.value)} /></label>
        <label className="grid gap-1"><span className="hud-label !text-dim">Subject</span><input id="mission-subject" className="field" value={d.subject} onChange={(e) => upd("subject", e.target.value)} required /></label>
        <label className="grid gap-1"><span className="hud-label !text-dim">Priority</span>
          <select id="mission-priority" className="field" value={d.priority} onChange={(e) => upd("priority", e.target.value)}>
            {["low", "normal", "high", "critical"].map((p) => <option key={p} value={p}>{p}</option>)}
          </select>
        </label>
        <label className="grid gap-1 sm:col-span-2"><span className="hud-label !text-dim">Message</span><textarea id="mission-message" rows={4} className="field" value={d.message} onChange={(e) => upd("message", e.target.value)} required /></label>
        <div className="flex items-center gap-3 sm:col-span-2">
          <button type="submit" className="btn-hud btn-solid" data-danger="true">Submit mission</button>
          <button type="button" className="btn-hud" onClick={() => set({ formDraft: { name: "", email: "", subject: "", priority: "normal", message: "" } })}>Reset form</button>
          {msg && <span className="text-sm text-ok" role="status">{msg}</span>}
        </div>
      </form>
      {missions.length > 0 && (
        <div className="mt-5">
          <p className="hud-label mb-2">Mission log ({missions.length})</p>
          <ul className="space-y-2" data-testid="missions">
            {missions.slice(0, 6).map((m) => (
              <li key={m.id} className="rounded-xl border border-primary/15 bg-black/20 px-3 py-2">
                <p className="font-semibold">{m.subject} <span className="font-mono text-[11px] uppercase text-warm">· {m.priority}</span></p>
                <p className="text-sm text-dim">{m.name}{m.email ? ` <${m.email}>` : ""} · {new Date(m.time).toLocaleString()}</p>
              </li>
            ))}
          </ul>
        </div>
      )}
    </Panel>
  );
}
