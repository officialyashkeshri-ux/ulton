"use client";

import { useEffect, useState } from "react";
import { useJarvis } from "@/jarvis/JarvisProvider";
import { calculate } from "@/lib/calc";
import { convert, resolveUnit, unitLabel } from "@/lib/units";
import { Btn, Icon, inputCls, Panel } from "@/components/ui";

const fmt = (s: number) => `${Math.floor(s / 3600) ? Math.floor(s / 3600) + ":" : ""}${String(Math.floor((s % 3600) / 60)).padStart(2, "0")}:${String(s % 60).padStart(2, "0")}`;

export default function ToolsPage() {
  return (
    <div className="mx-auto grid max-w-[1200px] gap-4 p-4 md:grid-cols-2 lg:p-6">
      <TimerTool />
      <CalculatorTool />
      <NotesTool />
      <ConverterTool />
    </div>
  );
}

function TimerTool() {
  const j = useJarvis();
  const [, tick] = useState(0);
  const [min, setMin] = useState("5");
  useEffect(() => { const i = setInterval(() => tick((x) => x + 1), 250); return () => clearInterval(i); }, []);
  return (
    <Panel id="timer" title="TIMER">
      <form className="flex gap-2" onSubmit={(e) => { e.preventDefault(); const m = parseFloat(min); if (m > 0) j.addTimer(Math.round(m * 60)); }}>
        <input value={min} onChange={(e) => setMin(e.target.value)} inputMode="decimal" className={inputCls} aria-label="Minutes" />
        <Btn type="submit" variant="primary">Start (min)</Btn>
      </form>
      <div className="mt-3 flex flex-wrap gap-1.5">
        {[1, 5, 10, 25].map((m) => <button key={m} onClick={() => j.addTimer(m * 60)} className="rounded-full border border-accent/25 px-3 py-1 text-xs hover:bg-accent/10">{m} min</button>)}
      </div>
      <ul className="mt-4 space-y-2">
        {j.timers.length === 0 && <li className="text-sm text-muted">No timers. Try “Set a timer for 2 minutes”.</li>}
        {j.timers.map((t) => {
          const left = Math.max(0, Math.round((t.endsAt - Date.now()) / 1000));
          const pct = t.done ? 100 : 100 - (left / t.total) * 100;
          return (
            <li key={t.id} className="rounded-xl bg-black/30 p-3">
              <div className="flex items-center gap-3">
                <span className={`font-hud text-2xl tabular-nums ${t.done ? "text-amber-300" : "text-accent"}`}>{t.done ? "DONE" : fmt(left)}</span>
                <span className="flex-1 text-sm text-muted">{t.label}</span>
                <button onClick={() => j.cancelTimer(t.id)} aria-label="Cancel timer" className="text-muted hover:text-red-300"><Icon name="x" className="h-4 w-4" /></button>
              </div>
              <div className="mt-2 h-1 overflow-hidden rounded bg-accent/10"><div className="h-full bg-accent transition-all" style={{ width: `${pct}%` }} /></div>
            </li>
          );
        })}
      </ul>
    </Panel>
  );
}

function CalculatorTool() {
  const j = useJarvis();
  const [expr, setExpr] = useState("");
  const [err, setErr] = useState("");
  const run = () => {
    try { const r = calculate(expr); j.pushCalc(expr, String(r)); setErr(""); setExpr(String(r)); }
    catch (e) { setErr((e as Error).message); }
  };
  const keys = ["7", "8", "9", "/", "4", "5", "6", "*", "1", "2", "3", "-", "0", ".", "^", "+", "(", ")", "%", "C"];
  return (
    <Panel id="calculator" title="CALCULATOR">
      <form onSubmit={(e) => { e.preventDefault(); run(); }} className="flex gap-2">
        <input value={expr} onChange={(e) => setExpr(e.target.value)} className={`${inputCls} text-right font-mono text-lg`} placeholder="(12 + 8) * 3^2" aria-label="Expression" />
        <Btn type="submit" variant="primary">=</Btn>
      </form>
      {err && <p className="mt-1 text-xs text-amber-300">{err}</p>}
      <div className="mt-3 grid grid-cols-4 gap-1.5">
        {keys.map((k) => (
          <button key={k} onClick={() => (k === "C" ? setExpr("") : setExpr((x) => x + k))} className="min-h-[44px] rounded-lg bg-black/30 font-mono text-ink hover:bg-accent/15">{k}</button>
        ))}
      </div>
      {j.calcHistory.length > 0 && (
        <ul className="mt-3 max-h-32 space-y-1 overflow-auto font-mono text-sm">
          {j.calcHistory.map((h, i) => <li key={i} className="flex justify-between gap-3 text-muted"><span className="truncate">{h.expr}</span><span className="text-accent">= {h.result}</span></li>)}
        </ul>
      )}
    </Panel>
  );
}

function NotesTool() {
  const j = useJarvis();
  const [text, setText] = useState("");
  return (
    <Panel id="notes" title={`NOTES (${j.notes.length})`}>
      <form className="flex gap-2" onSubmit={(e) => { e.preventDefault(); if (text.trim()) { j.addNote(text); setText(""); } }}>
        <input value={text} onChange={(e) => setText(e.target.value)} className={inputCls} placeholder="Write a note…" aria-label="New note" />
        <Btn type="submit" variant="primary">Add</Btn>
      </form>
      <ul className="mt-3 max-h-64 space-y-1.5 overflow-auto">
        {j.notes.length === 0 && <li className="text-sm text-muted">No notes. Say “Take a note: …”.</li>}
        {j.notes.map((n) => (
          <li key={n.id} className="flex items-start gap-2 rounded-lg bg-black/25 px-3 py-2">
            <span className="flex-1 whitespace-pre-wrap text-sm text-ink">{n.text}</span>
            <button onClick={() => j.deleteNote(n.id)} aria-label="Delete note" className="text-muted hover:text-red-300"><Icon name="trash" className="h-4 w-4" /></button>
          </li>
        ))}
      </ul>
    </Panel>
  );
}

const QUICK: [string, string][] = [["km", "mi"], ["kg", "lb"], ["c", "f"], ["gb", "mb"], ["h", "min"], ["ft", "m"]];

function ConverterTool() {
  const [value, setValue] = useState("10");
  const [from, setFrom] = useState("km");
  const [to, setTo] = useState("mi");
  let out = "", err = "";
  try { const v = parseFloat(value); if (!isNaN(v)) out = `${convert(v, from, to)} ${unitLabel(resolveUnit(to)!)}`; } catch (e) { err = (e as Error).message; }
  return (
    <Panel id="converter" title="UNIT CONVERTER">
      <div className="grid grid-cols-[minmax(0,1fr)_90px_24px_90px] items-center gap-2">
        <input value={value} onChange={(e) => setValue(e.target.value)} inputMode="decimal" className={inputCls} aria-label="Value" />
        <input value={from} onChange={(e) => setFrom(e.target.value)} className={inputCls} aria-label="From unit" />
        <span className="text-center text-muted">→</span>
        <input value={to} onChange={(e) => setTo(e.target.value)} className={inputCls} aria-label="To unit" />
      </div>
      <p className="mt-4 font-hud text-2xl text-accent">{err ? <span className="font-body text-sm text-amber-300">{err}</span> : out || "—"}</p>
      <div className="mt-3 flex flex-wrap gap-1.5">
        {QUICK.map(([a, b]) => <button key={a + b} onClick={() => { setFrom(a); setTo(b); }} className="rounded-full border border-accent/25 px-3 py-1 text-xs hover:bg-accent/10">{a} → {b}</button>)}
      </div>
      <p className="mt-3 text-xs text-muted">Units: mm cm m km in ft yd mi · mg g kg lb oz t · b kb mb gb tb · s min h d wk · c f k</p>
    </Panel>
  );
}
