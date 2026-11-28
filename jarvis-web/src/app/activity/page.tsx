"use client";

import { Panel } from "@/components/Panel";
import { useJarvis } from "@/state/store";

export default function ActivityPage() {
  const activity = useJarvis((s) => s.activity);
  const clear = useJarvis((s) => s.clearActivity);
  const tools = activity.filter((a) => a.kind === "tool");
  const ai = activity.filter((a) => a.kind === "ai" && a.ms);
  const avg = ai.length ? Math.round(ai.reduce((n, a) => n + (a.ms ?? 0), 0) / ai.length) : null;
  const stats: [string, string][] = [
    ["Events", String(activity.length)],
    ["Website actions", String(tools.length)],
    ["Action success", tools.length ? `${Math.round((tools.filter((t) => t.ok).length / tools.length) * 100)}%` : "-"],
    ["Avg Gemini turn", avg != null ? `${avg} ms` : "-"],
    ["Errors", String(activity.filter((a) => a.kind === "error").length)],
  ];
  return (
    <div className="mx-auto max-w-5xl space-y-4">
      <div className="grid grid-cols-2 gap-3 sm:grid-cols-5">
        {stats.map(([k, v]) => (
          <div key={k} className="hud-panel p-4 text-center">
            <p className="font-display text-2xl text-primary glow-text">{v}</p>
            <p className="hud-label mt-1 !text-dim">{k}</p>
          </div>
        ))}
      </div>
      <Panel title="AI Activity Monitor" section="activity" right={<button className="btn-hud btn-danger !py-1" data-danger="true" onClick={clear}>Clear log</button>}>
        <table className="w-full text-left text-sm">
          <thead className="hud-label"><tr><th className="py-2">Time</th><th>Type</th><th>Event</th><th className="hidden sm:table-cell">Detail</th><th className="text-right">ms</th></tr></thead>
          <tbody>
            {activity.length === 0 && <tr><td colSpan={5} className="py-4 text-dim">Nothing yet. Talk to JARVIS on the Command Center.</td></tr>}
            {activity.map((a) => (
              <tr key={a.id} className="border-t border-primary/10 align-top">
                <td className="py-2 pr-2 font-mono text-[12px] text-dim">{new Date(a.time).toLocaleTimeString()}</td>
                <td className="pr-2 font-mono text-[11px] uppercase text-primary">{a.kind}</td>
                <td className={`pr-2 ${a.ok === false ? "text-bad" : ""}`}>{a.title}</td>
                <td className="hidden max-w-md truncate pr-2 text-dim sm:table-cell">{a.detail}</td>
                <td className="text-right font-mono text-[12px] text-dim">{a.ms ?? ""}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </Panel>
    </div>
  );
}
