// Browser client for /api/chat: streams NDJSON events.
import type { ChatRequest, StreamEvent } from "@/lib/types";

export class ChatError extends Error {
  constructor(public code: string, message: string) { super(message); }
}

export async function streamChat(req: ChatRequest, onEvent: (e: StreamEvent) => void, signal?: AbortSignal): Promise<void> {
  let res: Response;
  try {
    res = await fetch("/api/chat", {
      method: "POST",
      headers: { "content-type": "application/json" },
      body: JSON.stringify(req),
      signal,
    });
  } catch (e) {
    if ((e as Error).name === "AbortError") throw e;
    throw new ChatError("network", "I can't reach the JARVIS server. Check your internet connection.");
  }
  if (!res.ok || !res.body) {
    let code = "upstream", message = `Server error ${res.status}.`;
    try { const j = await res.json(); code = j.code ?? code; message = j.message ?? message; } catch { /* not json */ }
    throw new ChatError(code, message);
  }
  const reader = res.body.getReader();
  const dec = new TextDecoder();
  let buf = "";
  for (;;) {
    const { value, done } = await reader.read();
    if (done) break;
    buf += dec.decode(value, { stream: true });
    let i: number;
    while ((i = buf.indexOf("\n")) >= 0) {
      const line = buf.slice(0, i).trim();
      buf = buf.slice(i + 1);
      if (!line) continue;
      let ev: StreamEvent;
      try { ev = JSON.parse(line); } catch { continue; }
      if (ev.type === "error") throw new ChatError(ev.code, ev.message);
      onEvent(ev);
    }
  }
}

export async function fetchStatus(): Promise<{ geminiConfigured: boolean; defaultModel: string; models: string[] } | null> {
  try {
    const r = await fetch("/api/status", { cache: "no-store" });
    return r.ok ? await r.json() : null;
  } catch {
    return null;
  }
}
