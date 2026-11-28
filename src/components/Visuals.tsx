"use client";

import { useEffect, useRef, useState } from "react";
import { AnimatePresence, motion } from "framer-motion";
import type { Status } from "@/jarvis/JarvisProvider";

/** Full-screen drifting particle field with connecting lines (respects the Particles setting). */
export function ParticleField({ density }: { density: "off" | "low" | "high" }) {
  const ref = useRef<HTMLCanvasElement>(null);
  useEffect(() => {
    if (density === "off") return;
    const c = ref.current!;
    const ctx = c.getContext("2d")!;
    const reduce = window.matchMedia("(prefers-reduced-motion: reduce)").matches;
    let w = 0, h = 0, raf = 0;
    const count = density === "high" ? (window.innerWidth < 640 ? 55 : 110) : 40;
    const ps = Array.from({ length: count }, () => ({ x: Math.random(), y: Math.random(), vx: (Math.random() - 0.5) * 0.0004, vy: (Math.random() - 0.5) * 0.0004, r: Math.random() * 1.4 + 0.3 }));
    const resize = () => {
      const dpr = Math.min(2, devicePixelRatio || 1);
      w = innerWidth; h = innerHeight;
      c.width = w * dpr; c.height = h * dpr;
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    };
    resize();
    addEventListener("resize", resize);
    const draw = () => {
      const col = getComputedStyle(document.documentElement).getPropertyValue("--accent").trim() || "0 229 255";
      ctx.clearRect(0, 0, w, h);
      for (const p of ps) {
        if (!reduce) { p.x = (p.x + p.vx + 1) % 1; p.y = (p.y + p.vy + 1) % 1; }
        ctx.fillStyle = `rgb(${col} / 0.55)`;
        ctx.beginPath();
        ctx.arc(p.x * w, p.y * h, p.r, 0, Math.PI * 2);
        ctx.fill();
      }
      ctx.lineWidth = 0.6;
      for (let i = 0; i < ps.length; i++) for (let j = i + 1; j < ps.length; j++) {
        const dx = (ps[i].x - ps[j].x) * w, dy = (ps[i].y - ps[j].y) * h;
        const d = dx * dx + dy * dy;
        if (d < 120 * 120) {
          ctx.strokeStyle = `rgb(${col} / ${0.12 * (1 - Math.sqrt(d) / 120)})`;
          ctx.beginPath(); ctx.moveTo(ps[i].x * w, ps[i].y * h); ctx.lineTo(ps[j].x * w, ps[j].y * h); ctx.stroke();
        }
      }
      raf = requestAnimationFrame(draw);
    };
    draw();
    return () => { cancelAnimationFrame(raf); removeEventListener("resize", resize); };
  }, [density]);
  if (density === "off") return null;
  return <canvas ref={ref} className="pointer-events-none fixed inset-0 -z-10 h-full w-full" aria-hidden="true" data-no-snapshot="true" />;
}

/** Live bar waveform: mic bands while listening, synthetic voice while speaking. */
export function Waveform({ status, bandsRef, levelRef, bars = 48, className = "" }: { status: Status; bandsRef: React.MutableRefObject<number[]>; levelRef: React.MutableRefObject<number>; bars?: number; className?: string }) {
  const ref = useRef<HTMLCanvasElement>(null);
  const statusRef = useRef(status);
  statusRef.current = status;
  useEffect(() => {
    const c = ref.current!;
    const ctx = c.getContext("2d")!;
    let raf = 0;
    const hist = new Array(bars).fill(0.04);
    const t0 = performance.now();
    const draw = (now: number) => {
      const t = (now - t0) / 1000;
      const dpr = Math.min(2, devicePixelRatio || 1);
      const w = c.clientWidth, h = c.clientHeight;
      if (c.width !== w * dpr) { c.width = w * dpr; c.height = h * dpr; }
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
      const st = statusRef.current;
      const col = getComputedStyle(document.documentElement).getPropertyValue("--accent").trim() || "0 229 255";
      const bands = bandsRef.current;
      const live = bands.some((b) => b > 0.02);
      for (let i = 0; i < bars; i++) {
        let v: number;
        if (st === "listening") v = live ? bands[Math.floor((i / bars) * bands.length * 0.7)] * 0.9 + 0.05 : 0.08 + levelRef.current * 0.8 * Math.abs(Math.sin(i * 0.7 + t * 9));
        else if (st === "speaking") v = 0.15 + 0.6 * Math.abs(Math.sin(i * 0.45 + t * 7)) * (0.5 + 0.5 * Math.sin(t * 3 + i * 0.1));
        else if (st === "thinking" || st === "executing") v = 0.1 + 0.15 * (0.5 + 0.5 * Math.sin(i * 0.35 - t * 6));
        else v = 0.04 + 0.02 * Math.sin(i * 0.5 + t);
        hist[i] += (v - hist[i]) * 0.3;
      }
      ctx.clearRect(0, 0, w, h);
      const bw = w / bars;
      for (let i = 0; i < bars; i++) {
        const bh = Math.max(2, hist[i] * h);
        ctx.fillStyle = `rgb(${col} / ${0.35 + hist[i] * 0.65})`;
        const x = i * bw + bw * 0.2;
        ctx.fillRect(x, (h - bh) / 2, bw * 0.6, bh);
      }
      raf = requestAnimationFrame(draw);
    };
    raf = requestAnimationFrame(draw);
    return () => cancelAnimationFrame(raf);
  }, [bandsRef, levelRef, bars]);
  return <canvas ref={ref} className={`h-14 w-full ${className}`} aria-hidden="true" />;
}

const BOOT_LINES = [
  "Initialising neural interface",
  "Linking Gemini cognition core",
  "Calibrating voice synthesis",
  "Mapping website controls",
  "Arming privacy safeguards",
  "All systems online",
];

/** Cinematic boot sequence, once per browser session. Click or press any key to skip. */
export function BootScreen() {
  const [show, setShow] = useState(false);
  const [line, setLine] = useState(0);
  useEffect(() => {
    let seen = false;
    try { seen = sessionStorage.getItem("jarvis.booted") === "1"; } catch { /* ignore */ }
    if (seen || window.matchMedia("(prefers-reduced-motion: reduce)").matches) return;
    setShow(true);
    const iv = setInterval(() => setLine((l) => l + 1), 330);
    const done = setTimeout(() => setShow(false), 2600);
    const skip = () => setShow(false);
    addEventListener("keydown", skip, { once: true });
    try { sessionStorage.setItem("jarvis.booted", "1"); } catch { /* ignore */ }
    return () => { clearInterval(iv); clearTimeout(done); removeEventListener("keydown", skip); };
  }, []);
  return (
    <AnimatePresence>
      {show && (
        <motion.div
          className="fixed inset-0 z-[100] flex items-center justify-center bg-void"
          initial={{ opacity: 1 }} exit={{ opacity: 0, scale: 1.04 }} transition={{ duration: 0.6 }}
          onClick={() => setShow(false)} data-no-snapshot="true"
        >
          <div className="w-[min(90vw,520px)] text-center">
            <motion.div className="mx-auto mb-8 h-28 w-28 rounded-full border-2 border-accent shadow-[0_0_80px_rgb(var(--accent)/0.6)]"
              initial={{ scale: 0.3, opacity: 0 }} animate={{ scale: [0.3, 1.15, 1], opacity: 1, rotate: 180 }} transition={{ duration: 1.4, ease: "easeOut" }}>
              <div className="m-5 h-[72px] w-[72px] rounded-full bg-[radial-gradient(circle,white,rgb(var(--accent))_45%,transparent_72%)]" />
            </motion.div>
            <motion.h1 className="font-hud text-3xl font-bold tracking-[0.5em] text-accent" initial={{ opacity: 0, y: 10 }} animate={{ opacity: 1, y: 0 }} transition={{ delay: 0.3 }}>
              J.A.R.V.I.S
            </motion.h1>
            <div className="mt-6 h-1 overflow-hidden rounded bg-accent/15">
              <motion.div className="h-full bg-accent" initial={{ width: "0%" }} animate={{ width: "100%" }} transition={{ duration: 2.3, ease: "easeInOut" }} />
            </div>
            <ul className="mt-5 space-y-1 text-left font-mono text-xs text-muted">
              {BOOT_LINES.slice(0, Math.min(line, BOOT_LINES.length)).map((l, i) => (
                <motion.li key={l} initial={{ opacity: 0, x: -8 }} animate={{ opacity: 1, x: 0 }}>
                  <span className="text-accent">{i === BOOT_LINES.length - 1 ? "✓" : "›"}</span> {l}
                </motion.li>
              ))}
            </ul>
          </div>
        </motion.div>
      )}
    </AnimatePresence>
  );
}
