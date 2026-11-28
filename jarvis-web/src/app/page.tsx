"use client";

import { motion } from "framer-motion";
import { interrupt, startListening, stopListening } from "@/agent/agent";
import { ActivityFeed, ConversationPanel, PhaseReadout, StatusPanel, VoiceDeck } from "@/components/Command";
import { Waveform } from "@/components/Effects";
import Orb from "@/components/Orb";
import { useJarvis } from "@/state/store";

export default function CommandCenter() {
  const phase = useJarvis((s) => s.phase);
  const listening = useJarvis((s) => s.listeningActive);

  /** Tap the core: talk, or interrupt JARVIS while it speaks/thinks. */
  const onCore = () => {
    if (phase === "speaking" || phase === "thinking" || phase === "processing") interrupt("tapped core");
    else if (listening) stopListening();
    else void startListening();
  };

  return (
    <div className="mx-auto grid max-w-[1600px] grid-cols-1 gap-4 xl:grid-cols-[minmax(320px,1fr)_minmax(420px,1.25fr)_minmax(300px,0.9fr)]">
      <div className="order-2 min-w-0 xl:order-1">
        <ConversationPanel className="h-[min(78vh,760px)]" />
      </div>

      <div className="order-1 flex min-w-0 flex-col items-center xl:order-2">
        <motion.button
          type="button"
          onClick={onCore}
          aria-label={phase === "speaking" ? "Interrupt JARVIS" : listening ? "Stop listening" : "Talk to JARVIS"}
          data-testid="core"
          className="relative aspect-square w-[min(92vw,560px,62vh)] cursor-pointer rounded-full outline-none"
          initial={{ opacity: 0, scale: 0.85 }}
          animate={{ opacity: 1, scale: 1 }}
          transition={{ duration: 1.2, ease: [0.2, 0.8, 0.2, 1] }}
        >
          <HudRing />
          <Orb className="absolute inset-0" />
        </motion.button>
        <PhaseReadout />
        <Waveform className="mt-2 h-14 w-[min(92vw,520px)]" />
        <div className="mt-4 w-full max-w-[560px]"><VoiceDeck /></div>
      </div>

      <div className="order-3 min-w-0 space-y-4">
        <StatusPanel />
        <ActivityFeed />
      </div>
    </div>
  );
}

/** Static HUD reticle around the core (SVG, rotates via CSS). */
function HudRing() {
  return (
    <svg viewBox="0 0 200 200" className="pointer-events-none absolute inset-0 h-full w-full opacity-70" aria-hidden>
      <g fill="none" stroke="var(--c-primary)" strokeWidth="0.35">
        <circle cx="100" cy="100" r="97" strokeDasharray="1 3" opacity="0.6" />
        <g style={{ transformOrigin: "100px 100px", animation: "spin 40s linear infinite" }}>
          <path d="M100 6 A94 94 0 0 1 186 62" strokeWidth="0.8" />
          <path d="M100 194 A94 94 0 0 1 14 138" strokeWidth="0.8" />
        </g>
        {Array.from({ length: 72 }, (_, i) => {
          const a = (i * 5 * Math.PI) / 180, r1 = i % 6 === 0 ? 88 : 90.5;
          return <line key={i} x1={100 + Math.cos(a) * r1} y1={100 + Math.sin(a) * r1} x2={100 + Math.cos(a) * 92} y2={100 + Math.sin(a) * 92} opacity="0.5" />;
        })}
      </g>
      <style>{"@keyframes spin{to{transform:rotate(360deg)}}"}</style>
    </svg>
  );
}
