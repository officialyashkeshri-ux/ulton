"use client";

import { AnimatePresence, motion } from "framer-motion";
import { useEffect, useRef, useState } from "react";
import { audioBus } from "@/agent/voice";
import { useJarvis } from "@/state/store";

/** Live waveform: microphone spectrum while listening, voice pulses while speaking. */
export function Waveform({ className = "", bars = 56 }: { className?: string; bars?: number }) {
  const ref = useRef<HTMLCanvasElement>(null);
  const phase = useJarvis((s) => s.phase);
  const phaseRef = useRef(phase);
  phaseRef.current = phase;

  useEffect(() => {
    const canvas = ref.current!;
    const ctx = canvas.getContext("2d")!;
    let raf = 0;
    const smooth = new Array(bars).fill(0);
    const draw = () => {
      raf = requestAnimationFrame(draw);
      if (document.hidden) return;
      const dpr = Math.min(window.devicePixelRatio, 2);
      const w = canvas.clientWidth, h = canvas.clientHeight;
      if (canvas.width !== w * dpr) { canvas.width = w * dpr; canvas.height = h * dpr; }
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
      ctx.clearRect(0, 0, w, h);
      const now = performance.now();
      const p = phaseRef.current;
      const mic = p === "listening" && audioBus.micActive ? audioBus.bands(bars) : null;
      const color = getComputedStyle(document.documentElement).getPropertyValue(p === "thinking" ? "--c-accent" : p === "processing" ? "--c-warm" : "--c-primary").trim() || "#00e5ff";
      for (let i = 0; i < bars; i++) {
        const x = i / (bars - 1);
        const centre = 1 - Math.abs(x - 0.5) * 1.6;
        let v: number;
        if (mic) v = mic[Math.abs(i - Math.floor(bars / 2)) % bars] * 1.2;
        else if (p === "speaking") v = audioBus.speechLevel(now) * centre * (0.55 + 0.45 * Math.sin(i * 0.9 + now / 70));
        else if (p === "listening") v = 0.12 * centre * (1 + Math.sin(i * 0.5 + now / 160));
        else if (p === "thinking" || p === "processing") v = 0.15 * (0.5 + 0.5 * Math.sin(i * 0.35 - now / 120)) * centre;
        else v = 0.03 + 0.02 * Math.sin(i * 0.4 + now / 600);
        smooth[i] += (Math.max(0.02, Math.min(1, v)) - smooth[i]) * 0.3;
        const bh = smooth[i] * h * 0.9;
        const bw = (w / bars) * 0.55;
        const bx = (i * w) / bars + (w / bars - bw) / 2;
        ctx.globalAlpha = 0.35 + 0.65 * centre;
        ctx.fillStyle = color;
        ctx.shadowColor = color;
        ctx.shadowBlur = 8;
        ctx.beginPath();
        ctx.roundRect(bx, h / 2 - bh / 2, bw, Math.max(2, bh), bw / 2);
        ctx.fill();
      }
    };
    draw();
    return () => cancelAnimationFrame(raf);
  }, [bars]);

  return <canvas ref={ref} className={className} aria-hidden data-testid="waveform" />;
}

/** Drifting holographic dust behind everything. */
export function ParticleField() {
  const ref = useRef<HTMLCanvasElement>(null);
  const reduced = useJarvis((s) => s.settings.reducedMotion);
  useEffect(() => {
    const canvas = ref.current!;
    const ctx = canvas.getContext("2d")!;
    const N = window.innerWidth < 700 ? 45 : 110;
    const pts = Array.from({ length: N }, () => ({ x: Math.random(), y: Math.random(), z: Math.random(), vx: (Math.random() - 0.5) * 0.00012, vy: -0.00004 - Math.random() * 0.00012 }));
    let raf = 0;
    const draw = () => {
      raf = requestAnimationFrame(draw);
      if (document.hidden) return;
      const w = (canvas.width = window.innerWidth), h = (canvas.height = window.innerHeight);
      const color = getComputedStyle(document.documentElement).getPropertyValue("--c-glow").trim() || "0 229 255";
      for (const p of pts) {
        if (!reduced) { p.x += p.vx; p.y += p.vy; }
        if (p.y < -0.02) { p.y = 1.02; p.x = Math.random(); }
        if (p.x < -0.02 || p.x > 1.02) p.x = Math.random();
        ctx.fillStyle = `rgb(${color.split(" ").join(",")},${0.12 + p.z * 0.4})`;
        ctx.beginPath();
        ctx.arc(p.x * w, p.y * h, 0.6 + p.z * 1.4, 0, Math.PI * 2);
        ctx.fill();
      }
    };
    draw();
    return () => cancelAnimationFrame(raf);
  }, [reduced]);
  return (
    <>
      <div aria-hidden className="pointer-events-none fixed inset-0 -z-10" style={{ background: "radial-gradient(ellipse at 50% 30%, rgb(var(--c-glow) / 0.14), transparent 60%), radial-gradient(ellipse at 80% 100%, rgb(var(--c-glow) / 0.06), transparent 50%), var(--c-bg)" }} />
      <div aria-hidden className="pointer-events-none fixed inset-0 -z-10 opacity-[0.06]" style={{ backgroundImage: "linear-gradient(rgb(var(--c-glow)) 1px, transparent 1px), linear-gradient(90deg, rgb(var(--c-glow)) 1px, transparent 1px)", backgroundSize: "46px 46px", maskImage: "radial-gradient(ellipse at center, black 30%, transparent 75%)" }} />
      <canvas ref={ref} aria-hidden className="pointer-events-none fixed inset-0 -z-10" />
    </>
  );
}

const BOOT_LINES = [
  "INITIALIZING J.A.R.V.I.S. CORE",
  "CALIBRATING HOLOGRAPHIC INTERFACE",
  "LINKING GEMINI NEURAL ENGINE",
  "VOICE SUBSYSTEMS: EN · HI · HINGLISH",
  "SECURITY PROTOCOLS ENGAGED",
  "ALL SYSTEMS ONLINE",
];

/** Cinematic start-up sequence, once per browser session (skippable, skipped for reduced motion). */
export function BootSequence() {
  const [show, setShow] = useState(false);
  const [line, setLine] = useState(0);
  useEffect(() => {
    const forced = new URLSearchParams(location.search).has("boot");
    if (!forced && (sessionStorage.getItem("jarvis-booted") || matchMedia("(prefers-reduced-motion: reduce)").matches || navigator.webdriver)) return;
    setShow(true);
    sessionStorage.setItem("jarvis-booted", "1");
    const iv = setInterval(() => setLine((l) => l + 1), 330);
    const done = setTimeout(() => { if (!forced) setShow(false); }, 2600);
    return () => { clearInterval(iv); clearTimeout(done); };
  }, []);
  return (
    <AnimatePresence>
      {show && (
        <motion.div className="fixed inset-0 z-[100] grid place-items-center bg-bg" exit={{ opacity: 0, scale: 1.08, filter: "blur(10px)" }} transition={{ duration: 0.7 }} onClick={() => setShow(false)}>
          <div className="w-[min(88vw,520px)]">
            <motion.div initial={{ scale: 0.4, opacity: 0, rotate: -90 }} animate={{ scale: 1, opacity: 1, rotate: 0 }} transition={{ duration: 1.1, ease: [0.2, 0.8, 0.2, 1] }}
              className="mx-auto mb-8 grid aspect-square w-40 place-items-center rounded-full border-2 border-primary/60" style={{ boxShadow: "0 0 60px rgb(var(--c-glow) / 0.5), inset 0 0 40px rgb(var(--c-glow) / 0.4)" }}>
              <div className="aspect-square w-16 animate-pulse rounded-full" style={{ background: "radial-gradient(circle, white, var(--c-primary) 45%, transparent 72%)" }} />
            </motion.div>
            <h1 className="glow-text text-center font-display text-3xl tracking-[0.45em] text-primary">J.A.R.V.I.S.</h1>
            <div className="mt-6 space-y-1 font-mono text-xs tracking-[0.18em] text-dim">
              {BOOT_LINES.slice(0, line).map((l, i) => (
                <motion.div key={l} initial={{ opacity: 0, x: -10 }} animate={{ opacity: 1, x: 0 }}>
                  <span className="text-primary">[{i === BOOT_LINES.length - 1 ? " OK " : " ·· "}]</span> {l}
                </motion.div>
              ))}
            </div>
            <div className="mt-5 h-[2px] overflow-hidden rounded bg-primary/15">
              <motion.div className="h-full bg-primary" initial={{ width: "0%" }} animate={{ width: "100%" }} transition={{ duration: 2.3, ease: "easeInOut" }} />
            </div>
            <p className="mt-4 text-center font-mono text-[10px] tracking-[0.3em] text-dim">TAP TO SKIP</p>
          </div>
        </motion.div>
      )}
    </AnimatePresence>
  );
}
