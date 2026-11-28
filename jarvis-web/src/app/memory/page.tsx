"use client";

import { useState } from "react";
import { Panel, Toggle } from "@/components/Panel";
import { containsSecret } from "@/lib/text";
import { useJarvis, type Memory } from "@/state/store";

export default function MemoryPage() {
  const s = useJarvis();
  const [k, setK] = useState("");
  const [v, setV] = useState("");
  const [err, setErr] = useState("");
  const [editing, setEditing] = useState<Memory | null>(null);

  const save = () => {
    if (!k.trim() || !v.trim()) return setErr("Both fields are required.");
    if (containsSecret(`${k} ${v}`)) return setErr("Not saved: that looks like a password, PIN, OTP or card number.");
    if (editing) s.updateMemory(editing.id, k, v); else s.remember(k, v);
    setK(""); setV(""); setErr(""); setEditing(null);
  };

  return (
    <div className="mx-auto grid max-w-6xl grid-cols-1 gap-4 lg:grid-cols-2">
      <div className="space-y-4">
        <Panel title="Memory Center" section="memories">
          <p className="text-dim">JARVIS uses these to personalise answers. They live only in this browser and are sent to Gemini only with your requests. Secrets are always refused.</p>
          <Toggle label="Memory enabled" hint="When off, nothing is remembered or sent" checked={s.settings.memoryEnabled} onChange={(x) => s.setSettings({ memoryEnabled: x })} />
          <form className="mt-3 grid gap-2 sm:grid-cols-[1fr_1.4fr_auto]" onSubmit={(e) => { e.preventDefault(); save(); }}>
            <input className="field" placeholder="What (e.g. preferred language)" value={k} onChange={(e) => setK(e.target.value)} aria-label="Memory name" />
            <input className="field" placeholder="Value (e.g. Python)" value={v} onChange={(e) => setV(e.target.value)} aria-label="Memory value" />
            <button className="btn-hud btn-solid" disabled={!s.settings.memoryEnabled}>{editing ? "Update" : "Add"}</button>
          </form>
          {err && <p className="mt-2 text-sm text-bad" role="alert">{err}</p>}
          <ul className="mt-4 space-y-2" data-testid="memory-list">
            {s.memories.length === 0 && <li className="text-dim">No memories yet. Say “remember that I prefer TypeScript”.</li>}
            {s.memories.map((m) => (
              <li key={m.id} className="flex items-center gap-3 rounded-xl border border-primary/15 bg-black/20 px-3 py-2">
                <div className="min-w-0 flex-1">
                  <p className="font-mono text-[11px] uppercase tracking-wider text-primary">{m.key}</p>
                  <p className="break-words">{m.value}</p>
                </div>
                <button className="btn-hud !px-3 !py-1" onClick={() => { setEditing(m); setK(m.key); setV(m.value); }} aria-label={`Edit ${m.key}`}>Edit</button>
                <button className="btn-hud btn-danger !px-3 !py-1" onClick={() => s.deleteMemory(m.id)} aria-label={`Delete ${m.key}`}>Delete</button>
              </li>
            ))}
          </ul>
        </Panel>
      </div>
      <Panel title="Chat History" section="history" right={<button className="btn-hud !py-1" onClick={s.newChat}>New chat</button>}>
        <ul className="space-y-2">
          {s.sessions.map((x) => (
            <li key={x.id} className={`flex items-center gap-2 rounded-xl border px-3 py-2 ${x.id === s.currentId ? "border-primary/60 bg-primary/10" : "border-primary/15 bg-black/20"}`}>
              <button className="min-w-0 flex-1 text-left" onClick={() => s.selectChat(x.id)}>
                <p className="truncate font-semibold">{x.title}</p>
                <p className="font-mono text-[11px] text-dim">{new Date(x.updatedAt).toLocaleString()} · {x.messages.filter((m) => m.role !== "action").length} messages</p>
              </button>
              <button className="btn-hud btn-danger !px-3 !py-1" onClick={() => s.deleteChat(x.id)} aria-label={`Delete chat ${x.title}`}>Delete</button>
            </li>
          ))}
        </ul>
        <div className="mt-4 flex flex-wrap gap-2">
          <button className="btn-hud" onClick={() => {
            const blob = new Blob([JSON.stringify(s.sessions.map(({ title, createdAt, messages }) => ({ title, createdAt, messages })), null, 2)], { type: "application/json" });
            const a = document.createElement("a"); a.href = URL.createObjectURL(blob); a.download = "jarvis-chats.json"; a.click(); URL.revokeObjectURL(a.href);
          }}>Export chats</button>
          <button className="btn-hud btn-danger" data-danger="true" onClick={() => { if (confirm("Delete all conversations?")) s.clearChats(); }}>Clear all chats</button>
        </div>
      </Panel>
    </div>
  );
}
