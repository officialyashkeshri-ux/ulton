"use client";

import { useEffect, useRef } from "react";
import type { Status } from "@/jarvis/JarvisProvider";

const STATE_RGB: Record<Status, string | null> = {
  idle: null, // uses theme accent
  listening: "0 255 170",
  thinking: "170 110 255",
  speaking: null,
  executing: "255 196 0",
};

function cssRgb(name: string, fallback: string) {
  if (typeof window === "undefined") return fallback;
  return getComputedStyle(document.documentElement).getPropertyValue(name).trim() || fallback;
}

/**
 * The living JARVIS core: a true 3D point sphere (rotated + perspective-projected),
 * HUD rings and orbiting sparks. Reacts to state and live microphone level.
 */
export function Orb({ status, levelRef, size = 520, className = "" }: { status: Status; levelRef: React.MutableRefObject<number>; size?: number; className?: string }) {
  const canvasRef = useRef<HTMLCanvasElement>(null);
  const statusRef = useRef(status);
  statusRef.current = status;

  useEffect(() => {
    const canvas = canvasRef.current!;
    const ctx = canvas.getContext("2d")!;
    const reduce = window.matchMedia("(prefers-reduced-motion: reduce)").matches;
    const N = window.innerWidth < 640 ? 700 : 1100;
    // Fibonacci sphere
    const pts: { x: number; y: number; z: number; seed: number }[] = [];
    const golden = Math.PI * (3 - Math.sqrt(5));
    for (let i = 0; i < N; i++) {
      const y = 1 - (i / (N - 1)) * 2;
      const r = Math.sqrt(1 - y * y);
      const th = golden * i;
      pts.push({ x: Math.cos(th) * r, y, z: Math.sin(th) * r, seed: Math.random() * Math.PI * 2 });
    }
    const sparks = Array.from({ length: 40 }, () => ({ a: Math.random() * Math.PI * 2, r: 1.25 + Math.random() * 0.5, s: (Math.random() * 0.6 + 0.2) * (Math.random() < 0.5 ? -1 : 1), tilt: Math.random() * Math.PI }));

    let raf = 0;
    let w = 0, h = 0, dpr = 1;
    let rotY = 0, rotX = 0.35, energy = 0.1, spin = 0.003;
    let col = cssRgb("--accent", "0 229 255");
    let colorTimer = 0;

    const resize = () => {
      dpr = Math.min(2, window.devicePixelRatio || 1);
      const rect = canvas.getBoundingClientRect();
      w = rect.width; h = rect.height;
      canvas.width = Math.round(w * dpr);
      canvas.height = Math.round(h * dpr);
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    };
    resize();
    const ro = new ResizeObserver(resize);
    ro.observe(canvas);

    const t0 = performance.now();
    const frame = (now: number) => {
      const t = (now - t0) / 1000;
      const st = statusRef.current;
      const lvl = levelRef.current;
      if (st !== "listening") levelRef.current *= 0.9; // decay speech boundary spikes

      if (++colorTimer % 30 === 1) col = STATE_RGB[st] ?? cssRgb("--accent", "0 229 255");
      const targetEnergy =
        st === "listening" ? 0.25 + lvl * 0.9 :
        st === "speaking" ? 0.45 + 0.35 * Math.abs(Math.sin(t * 9)) + lvl * 0.3 :
        st === "thinking" ? 0.5 :
        st === "executing" ? 0.6 : 0.12;
      energy += (targetEnergy - energy) * 0.12;
      const targetSpin = st === "thinking" ? 0.022 : st === "executing" ? 0.03 : st === "speaking" ? 0.008 : 0.003;
      spin += (targetSpin - spin) * 0.05;
      if (!reduce) { rotY += spin; rotX = 0.35 + Math.sin(t * 0.3) * 0.15; }

      ctx.clearRect(0, 0, w, h);
      const cx = w / 2, cy = h / 2;
      const R = Math.min(w, h) * 0.28;

      // halo
      const halo = ctx.createRadialGradient(cx, cy, R * 0.2, cx, cy, R * 2.1);
      halo.addColorStop(0, `rgb(${col} / ${0.22 + energy * 0.25})`);
      halo.addColorStop(0.45, `rgb(${col} / ${0.06 + energy * 0.06})`);
      halo.addColorStop(1, "rgb(0 0 0 / 0)");
      ctx.fillStyle = halo;
      ctx.fillRect(0, 0, w, h);

      // HUD rings
      ctx.lineCap = "round";
      const ring = (r: number, width: number, alpha: number, segs: number, sweep: number, rot: number) => {
        ctx.strokeStyle = `rgb(${col} / ${alpha})`;
        ctx.lineWidth = width;
        for (let k = 0; k < segs; k++) {
          const a0 = rot + (k / segs) * Math.PI * 2;
          ctx.beginPath();
          ctx.arc(cx, cy, r, a0, a0 + sweep);
          ctx.stroke();
        }
      };
      ring(R * 1.62, 1, 0.25, 1, Math.PI * 2, 0);
      ring(R * 1.55, 3, 0.75, 3, 0.9, rotY * 0.8);
      ring(R * 1.42, 2, 0.5, 4, 0.5, -rotY * 1.3);
      ring(R * 1.75, 1.5, 0.35, 12, 0.12, rotY * 0.4);
      // ticks
      ctx.strokeStyle = `rgb(${col} / 0.55)`;
      ctx.lineWidth = 1;
      for (let i = 0; i < 90; i++) {
        const a = (i / 90) * Math.PI * 2 - rotY * 0.25;
        const long = i % 15 === 0;
        const r1 = R * (long ? 1.84 : 1.88), r2 = R * 1.95;
        ctx.beginPath();
        ctx.moveTo(cx + Math.cos(a) * r1, cy + Math.sin(a) * r1);
        ctx.lineTo(cx + Math.cos(a) * r2, cy + Math.sin(a) * r2);
        ctx.stroke();
      }

      // sphere points
      const cY = Math.cos(rotY), sY = Math.sin(rotY), cX = Math.cos(rotX), sX = Math.sin(rotX);
      const fov = 2.6;
      for (const p of pts) {
        const wob = 1 + energy * 0.22 * Math.sin(p.seed * 3 + t * (st === "speaking" ? 7 : 3) + p.y * 4) + (st === "listening" ? lvl * 0.18 * Math.sin(p.seed + t * 12) : 0);
        let x = p.x * wob, y = p.y * wob, z = p.z * wob;
        const x1 = x * cY - z * sY; const z1 = x * sY + z * cY;
        const y2 = y * cX - z1 * sX; const z2 = y * sX + z1 * cX;
        x = x1; y = y2; z = z2;
        const scale = fov / (fov + z);
        const px = cx + x * R * scale, py = cy + y * R * scale;
        const depth = (1 - z) / 2; // 0 back → 1 front
        const a = 0.15 + depth * 0.85;
        const s = (0.6 + depth * 1.5) * (1 + energy * 0.4);
        ctx.fillStyle = `rgb(${col} / ${a})`;
        ctx.fillRect(px - s / 2, py - s / 2, s, s);
      }

      // core
      const coreR = R * (0.42 + energy * 0.12 + (reduce ? 0 : Math.sin(t * 2) * 0.02));
      const core = ctx.createRadialGradient(cx, cy, 0, cx, cy, coreR);
      core.addColorStop(0, "rgb(255 255 255 / 0.95)");
      core.addColorStop(0.25, `rgb(${col} / 0.9)`);
      core.addColorStop(0.7, `rgb(${col} / 0.25)`);
      core.addColorStop(1, "rgb(0 0 0 / 0)");
      ctx.fillStyle = core;
      ctx.beginPath();
      ctx.arc(cx, cy, coreR, 0, Math.PI * 2);
      ctx.fill();

      // orbiting sparks
      for (const sp of sparks) {
        sp.a += sp.s * (0.004 + energy * 0.02);
        const ex = Math.cos(sp.a) * sp.r * R;
        const ey = Math.sin(sp.a) * sp.r * R * Math.cos(sp.tilt);
        ctx.fillStyle = `rgb(${col} / 0.8)`;
        ctx.beginPath();
        ctx.arc(cx + ex, cy + ey, 1.4 + energy * 1.2, 0, Math.PI * 2);
        ctx.fill();
      }

      raf = requestAnimationFrame(frame);
    };
    raf = requestAnimationFrame(frame);
    return () => { cancelAnimationFrame(raf); ro.disconnect(); };
  }, [levelRef]);

  return <canvas ref={canvasRef} className={className} style={{ width: "100%", height: "100%", maxWidth: size, maxHeight: size, aspectRatio: "1" }} aria-hidden="true" />;
}
