"use client";

import { useState } from "react";
import { useJarvis } from "@/jarvis/JarvisProvider";
import { Btn, Icon, inputCls, Panel, Toggle } from "@/components/ui";

export default function MemoryPage() {
  const j = useJarvis();
  const [text, setText] = useState("");
  const [msg, setMsg] = useState("");
  const [editing, setEditing] = useState<string | null>(null);
  const [draft, setDraft] = useState("");

  return (
    <div className="mx-auto grid max-w-[1100px] gap-4 p-4 lg:grid-cols-[340px_minmax(0,1fr)] lg:p-6">
      <div className="space-y-4">
        <Panel title="MEMORY CONTROLS">
          <Toggle label="Memory" hint="JARVIS uses these facts to personalise replies" checked={j.settings.memoryEnabled} onChange={(v) => j.updateSettings({ memoryEnabled: v })} />
          <Toggle label="Save chat history" hint="Keep conversations in this browser" checked={j.settings.historyEnabled} onChange={(v) => j.updateSettings({ historyEnabled: v })} />
          <p className="mt-3 text-xs leading-relaxed text-muted">Everything is stored only in this browser (localStorage). Memories are sent to Gemini with each request so it can use them. Passwords, OTPs, PINs and card numbers are always refused.</p>
        </Panel>
        <Panel title="ADD A MEMORY">
          <form onSubmit={(e) => { e.preventDefault(); const ok = j.addMemory(text); setMsg(ok ? "Saved." : "Not saved — empty or looks like a secret."); if (ok) setText(""); }}>
            <input value={text} onChange={(e) => setText(e.target.value)} className={inputCls} placeholder="e.g. I prefer Hinglish replies" aria-label="New memory" />
            <Btn type="submit" variant="primary" className="mt-3 w-full">Save memory</Btn>
          </form>
          {msg && <p className="mt-2 text-xs text-muted">{msg}</p>}
        </Panel>
      </div>

      <Panel id="memories" title={`MEMORIES (${j.memories.length})`} action={j.memories.length > 0 && <Btn variant="danger" className="min-h-[36px] text-xs" onClick={j.clearMemories}>Delete all</Btn>}>
        {j.memories.length === 0 && <p className="text-sm text-muted">No memories yet. Say “Remember that …”.</p>}
        <ul className="divide-y divide-white/5">
          {j.memories.map((m) => (
            <li key={m.id} className="flex items-center gap-3 py-2.5">
              {editing === m.id ? (
                <form className="flex flex-1 gap-2" onSubmit={(e) => { e.preventDefault(); if (j.updateMemory(m.id, draft)) setEditing(null); }}>
                  <input value={draft} onChange={(e) => setDraft(e.target.value)} className={inputCls} autoFocus aria-label="Edit memory" />
                  <Btn type="submit" variant="primary">Save</Btn>
                  <Btn onClick={() => setEditing(null)}>Cancel</Btn>
                </form>
              ) : (
                <>
                  <span className="flex-1 text-[15px] text-ink">{m.text}<span className="block text-[11px] text-muted">{new Date(m.ts).toLocaleString()}</span></span>
                  <button onClick={() => { setEditing(m.id); setDraft(m.text); }} aria-label="Edit" className="rounded-lg p-2 text-muted hover:text-accent"><Icon name="edit" className="h-4 w-4" /></button>
                  <button onClick={() => j.deleteMemory(m.id)} aria-label="Delete" className="rounded-lg p-2 text-muted hover:text-red-300"><Icon name="trash" className="h-4 w-4" /></button>
                </>
              )}
            </li>
          ))}
        </ul>
      </Panel>
    </div>
  );
}
