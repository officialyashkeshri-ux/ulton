"use client";

import { motion } from "framer-motion";
import { useJarvis, type Mode } from "@/jarvis/JarvisProvider";
import { Orb } from "@/components/Orb";
import { Waveform } from "@/components/Visuals";
import { Dot, Icon, Panel, useMounted } from "@/components/ui";
import { STATUS_LABEL } from "@/components/Shell";
import { ChatInput, MessageList } from "@/components/Chat";
import { Speaker } from "@/jarvis/voice";
import { screenShareSupported } from "@/jarvis/media";

const SUGGESTIONS = [
  "What can you do?",
  "Change the theme to gold",
  "Set a timer for 2 minutes",
  "What is 18% of 4,250?",
  "Mujhe ek chhota motivational quote do",
  "What's on my screen?",
];

const MODES: { id: Mode; label: string }[] = [
  { id: "push-to-talk", label: "Tap to talk" },
  { id: "continuous", label: "Continuous" },
  { id: "wake-word", label: "Hey Jarvis" },
];

export default function CorePage() {
  const j = useJarvis();
  const mounted = useMounted();
  const ttsOk = mounted && Speaker.supported();
  const shareOk = mounted && screenShareSupported();
  const live = j.status !== "idle";
  const hint = mounted && !j.sttSupported
    ? "Voice input isn't supported in this browser — type below, or use Chrome / Edge."
    : j.settings.mode === "wake-word" ? "Tap the core to arm, then say “Hey Jarvis …”"
    : j.settings.mode === "continuous" ? "Tap the core once — JARVIS keeps listening while this tab is open."
    : "Tap the core and speak";

  return (
    <div className="mx-auto grid max-w-[1400px] gap-4 p-4 lg:grid-cols-[300px_minmax(0,1fr)_340px] lg:p-6">
      {/* Left: system status */}
      <div className="order-2 space-y-4 lg:order-1">
        <Panel id="status" title="SYSTEM STATUS">
          <ul className="space-y-2.5 text-sm">
            <StatusRow label="Gemini brain" ok={!!j.apiStatus?.geminiConfigured} warn={j.apiStatus === null} value={j.apiStatus ? (j.apiStatus.geminiConfigured ? j.settings.model : "Key missing") : "Checking…"} />
            <StatusRow label="Speech recognition" ok={j.sttSupported} value={j.sttSupported ? j.settings.lang : "Unsupported"} />
            <StatusRow label="Speech output" ok={ttsOk && j.voices.length > 0} warn={ttsOk} value={`${j.voices.length} voices`} />
            <StatusRow label="Microphone" ok={j.micPermission === "granted"} warn={j.micPermission === "prompt" || j.micPermission === "unknown"} value={j.micPermission === "unknown" ? "Not asked" : j.micPermission} />
            <StatusRow label="Screen sharing" ok={!!j.screenStream} warn={shareOk} value={j.screenStream ? "Active" : !mounted ? "…" : shareOk ? "Off" : "Unsupported"} />
            <StatusRow label="Memory" ok={j.settings.memoryEnabled} warn value={j.settings.memoryEnabled ? `${j.memories.length} items` : "Disabled"} />
          </ul>
        </Panel>
        <Panel title="LISTENING MODE">
          <div className="grid grid-cols-3 gap-1.5 rounded-xl bg-black/30 p-1">
            {MODES.map((m) => (
              <button key={m.id} onClick={() => j.updateSettings({ mode: m.id })}
                className={`min-h-[40px] rounded-lg text-xs transition ${j.settings.mode === m.id ? "bg-accent text-black" : "text-muted hover:text-ink"}`}>{m.label}</button>
            ))}
          </div>
          <p className="mt-3 text-xs leading-relaxed text-muted">Continuous and Hey Jarvis modes work while this tab is visible. Browsers stop the microphone when the tab is hidden.</p>
        </Panel>
      </div>

      {/* Centre: the core */}
      <div className="order-1 flex flex-col items-center lg:order-2">
        <button onClick={j.toggleMic} aria-label={live ? "Stop or interrupt JARVIS" : "Talk to JARVIS"}
          className="relative aspect-square w-full max-w-[560px] rounded-full focus-visible:outline-none">
          <Orb status={j.status} levelRef={j.levelRef} size={560} className="mx-auto" />
          <span className="absolute inset-0 m-auto flex h-14 w-14 items-center justify-center text-white/90">
            <Icon name={j.status === "listening" ? "mic" : live ? "stop" : "mic"} className="h-7 w-7 drop-shadow-[0_0_6px_black]" />
          </span>
        </button>
        <motion.p key={j.status} initial={{ opacity: 0, y: 6 }} animate={{ opacity: 1, y: 0 }} className="-mt-4 font-hud text-xl font-bold tracking-[0.35em] text-accent sm:text-2xl">
          {STATUS_LABEL[j.status].toUpperCase()}
        </motion.p>
        <p className="mt-2 text-center text-sm text-muted">{hint}</p>
        <div className="mt-3 w-full max-w-[560px]"><Waveform status={j.status} bandsRef={j.bandsRef} levelRef={j.levelRef} /></div>
        <div className="mt-2 min-h-[3.5rem] w-full max-w-[640px] text-center text-lg leading-snug text-ink">
          {j.partial ? <span className="text-ink/80">“{j.partial}”</span> : j.streaming ? <span className="line-clamp-3">{j.streaming}</span> : null}
        </div>
        <div className="mt-2 flex max-w-[640px] flex-wrap justify-center gap-2">
          {SUGGESTIONS.map((s) => (
            <button key={s} onClick={() => j.sendText(s, { speak: true })} className="rounded-full border border-accent/30 bg-black/30 px-3 py-1.5 text-xs text-ink/90 hover:bg-accent/10">{s}</button>
          ))}
        </div>
      </div>

      {/* Right: live transcript */}
      <div className="order-3 lg:sticky lg:top-4 lg:self-start">
        <Panel title="LIVE TRANSCRIPT" className="flex max-h-[70vh] flex-col">
          <div className="-mx-1 min-h-[180px] flex-1 overflow-y-auto px-1"><MessageList compact /></div>
          <div className="mt-3"><ChatInput /></div>
        </Panel>
      </div>
    </div>
  );
}

function StatusRow({ label, ok, warn, value }: { label: string; ok: boolean; warn?: boolean; value: string }) {
  return (
    <li className="flex items-center gap-2.5">
      <Dot ok={ok} warn={warn} />
      <span className="flex-1 text-ink/90">{label}</span>
      <span className="truncate text-xs text-muted">{value}</span>
    </li>
  );
}
