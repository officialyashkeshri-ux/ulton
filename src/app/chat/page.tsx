"use client";

import { useJarvis } from "@/jarvis/JarvisProvider";
import { ChatInput, MessageList } from "@/components/Chat";
import { Btn, Icon, Panel } from "@/components/ui";

export default function ChatPage() {
  const j = useJarvis();
  return (
    <div className="mx-auto grid max-w-[1300px] gap-4 p-4 lg:grid-cols-[minmax(0,1fr)_300px] lg:p-6">
      <Panel id="conversation" title="AI CONVERSATION" className="flex min-h-[70vh] flex-col"
        action={<Btn onClick={j.newChat} className="min-h-[36px] text-xs"><Icon name="plus" className="h-4 w-4" />New chat</Btn>}>
        <div className="flex-1 overflow-y-auto pr-1"><MessageList /></div>
        <div className="mt-4"><ChatInput allowImage autoFocus /></div>
        <p className="mt-2 text-xs text-muted">Typed messages get text replies. Speak, or switch to Continuous mode, for spoken replies. Attach an image to ask about it.</p>
      </Panel>
      <Panel id="history" title="CHAT HISTORY">
        {!j.settings.historyEnabled && <p className="mb-2 text-xs text-amber-300">History saving is off (Settings).</p>}
        {j.sessions.length === 0 && <p className="text-sm text-muted">Past conversations appear here when you start a new chat.</p>}
        <ul className="space-y-1.5">
          {j.sessions.map((s) => (
            <li key={s.id} className="group flex items-center gap-2 rounded-lg px-2 py-2 hover:bg-accent/10">
              <button onClick={() => j.openSession(s.id)} className="min-w-0 flex-1 text-left">
                <span className="block truncate text-sm text-ink">{s.title}</span>
                <span className="text-[11px] text-muted">{new Date(s.ts).toLocaleString()} · {s.messages.filter((m) => m.role === "user").length} messages</span>
              </button>
              <button onClick={() => j.deleteSession(s.id)} aria-label="Delete conversation" className="text-muted opacity-60 hover:text-red-300 group-hover:opacity-100"><Icon name="trash" className="h-4 w-4" /></button>
            </li>
          ))}
        </ul>
        {j.sessions.length > 0 && <Btn variant="danger" className="mt-3 w-full" onClick={j.clearHistory}>Clear all history</Btn>}
      </Panel>
    </div>
  );
}
