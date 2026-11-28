"use client";

import { useEffect, useRef, useState } from "react";
import * as THREE from "three";
import { audioBus } from "@/agent/voice";
import { useJarvis, type Phase } from "@/state/store";

/* Ashima Arts 3D simplex noise (MIT). */
const NOISE = /* glsl */ `
vec3 mod289(vec3 x){return x-floor(x*(1.0/289.0))*289.0;}
vec4 mod289(vec4 x){return x-floor(x*(1.0/289.0))*289.0;}
vec4 permute(vec4 x){return mod289(((x*34.0)+1.0)*x);}
vec4 taylorInvSqrt(vec4 r){return 1.79284291400159-0.85373472095314*r;}
float snoise(vec3 v){
  const vec2 C=vec2(1.0/6.0,1.0/3.0); const vec4 D=vec4(0.0,0.5,1.0,2.0);
  vec3 i=floor(v+dot(v,C.yyy)); vec3 x0=v-i+dot(i,C.xxx);
  vec3 g=step(x0.yzx,x0.xyz); vec3 l=1.0-g; vec3 i1=min(g.xyz,l.zxy); vec3 i2=max(g.xyz,l.zxy);
  vec3 x1=x0-i1+C.xxx; vec3 x2=x0-i2+C.yyy; vec3 x3=x0-D.yyy; i=mod289(i);
  vec4 p=permute(permute(permute(i.z+vec4(0.0,i1.z,i2.z,1.0))+i.y+vec4(0.0,i1.y,i2.y,1.0))+i.x+vec4(0.0,i1.x,i2.x,1.0));
  float n_=0.142857142857; vec3 ns=n_*D.wyz-D.xzx; vec4 j=p-49.0*floor(p*ns.z*ns.z);
  vec4 x_=floor(j*ns.z); vec4 y_=floor(j-7.0*x_); vec4 x=x_*ns.x+ns.yyyy; vec4 y=y_*ns.x+ns.yyyy; vec4 h=1.0-abs(x)-abs(y);
  vec4 b0=vec4(x.xy,y.xy); vec4 b1=vec4(x.zw,y.zw); vec4 s0=floor(b0)*2.0+1.0; vec4 s1=floor(b1)*2.0+1.0; vec4 sh=-step(h,vec4(0.0));
  vec4 a0=b0.xzyw+s0.xzyw*sh.xxyy; vec4 a1=b1.xzyw+s1.xzyw*sh.zzww;
  vec3 p0=vec3(a0.xy,h.x); vec3 p1=vec3(a0.zw,h.y); vec3 p2=vec3(a1.xy,h.z); vec3 p3=vec3(a1.zw,h.w);
  vec4 norm=taylorInvSqrt(vec4(dot(p0,p0),dot(p1,p1),dot(p2,p2),dot(p3,p3))); p0*=norm.x; p1*=norm.y; p2*=norm.z; p3*=norm.w;
  vec4 m=max(0.6-vec4(dot(x0,x0),dot(x1,x1),dot(x2,x2),dot(x3,x3)),0.0); m=m*m;
  return 42.0*dot(m*m,vec4(dot(p0,x0),dot(p1,x1),dot(p2,x2),dot(p3,x3)));
}`;

const PHASE_STYLE: Record<Phase, { turbulence: number; swirl: number; color: "primary" | "accent" | "warm"; bright: number }> = {
  idle: { turbulence: 0.06, swirl: 0.08, color: "primary", bright: 0.75 },
  listening: { turbulence: 0.12, swirl: 0.16, color: "primary", bright: 1.0 },
  thinking: { turbulence: 0.2, swirl: 0.9, color: "accent", bright: 0.95 },
  speaking: { turbulence: 0.1, swirl: 0.22, color: "primary", bright: 1.15 },
  processing: { turbulence: 0.16, swirl: 0.6, color: "warm", bright: 1.0 },
};

function cssColor(name: string, fallback: string) {
  const v = getComputedStyle(document.documentElement).getPropertyValue(name).trim();
  return new THREE.Color(v || fallback);
}

function webglAvailable() {
  try {
    const c = document.createElement("canvas");
    return !!(c.getContext("webgl2") || c.getContext("webgl"));
  } catch { return false; }
}

export default function Orb({ className = "" }: { className?: string }) {
  const host = useRef<HTMLDivElement>(null);
  const [fallback, setFallback] = useState(false);
  const phase = useJarvis((s) => s.phase);
  const theme = useJarvis((s) => s.settings.theme);
  const reduced = useJarvis((s) => s.settings.reducedMotion);
  const live = useRef({ phase, theme, reduced, interim: "" });
  live.current.phase = phase;
  live.current.theme = theme;
  live.current.reduced = reduced;
  const interim = useJarvis((s) => s.interim);
  live.current.interim = interim;

  useEffect(() => {
    const el = host.current;
    if (!el) return;
    if (!webglAvailable()) { setFallback(true); return; }

    const renderer = new THREE.WebGLRenderer({ antialias: true, alpha: true, powerPreference: "high-performance", preserveDrawingBuffer: false });
    renderer.setPixelRatio(Math.min(window.devicePixelRatio, 2));
    renderer.setClearColor(0x000000, 0);
    el.appendChild(renderer.domElement);
    renderer.domElement.style.width = "100%";
    renderer.domElement.style.height = "100%";

    const scene = new THREE.Scene();
    const camera = new THREE.PerspectiveCamera(42, 1, 0.1, 50);
    camera.position.set(0, 0, 6.2);

    // ---------------------------------------------------------------- particle shell
    const COUNT = window.innerWidth < 700 ? 2600 : 4200;
    const pos = new Float32Array(COUNT * 3);
    const seed = new Float32Array(COUNT);
    const golden = Math.PI * (3 - Math.sqrt(5));
    for (let i = 0; i < COUNT; i++) {
      const y = 1 - (i / (COUNT - 1)) * 2;
      const r = Math.sqrt(1 - y * y);
      const th = golden * i;
      pos.set([Math.cos(th) * r * 1.45, y * 1.45, Math.sin(th) * r * 1.45], i * 3);
      seed[i] = Math.random();
    }
    const shellGeo = new THREE.BufferGeometry();
    shellGeo.setAttribute("position", new THREE.BufferAttribute(pos, 3));
    shellGeo.setAttribute("aSeed", new THREE.BufferAttribute(seed, 1));
    const uniforms = {
      uTime: { value: 0 },
      uLevel: { value: 0 },
      uTurb: { value: 0.06 },
      uBright: { value: 0.8 },
      uColA: { value: new THREE.Color("#00e5ff") },
      uColB: { value: new THREE.Color("#2979ff") },
      uPx: { value: renderer.getPixelRatio() },
    };
    const shellMat = new THREE.ShaderMaterial({
      uniforms,
      transparent: true,
      depthWrite: false,
      blending: THREE.AdditiveBlending,
      vertexShader: /* glsl */ `
        ${NOISE}
        uniform float uTime, uLevel, uTurb, uPx;
        attribute float aSeed;
        varying float vMix; varying float vAlpha;
        void main(){
          vec3 n = normalize(position);
          float t = uTime * 0.35;
          float d = snoise(n * 1.7 + vec3(t, t * 0.7, -t * 0.5));
          float d2 = snoise(n * 4.0 - vec3(t * 1.6));
          float disp = d * (uTurb + uLevel * 0.42) + d2 * 0.04 * (0.4 + uLevel);
          vec3 p = position + n * disp;
          vec4 mv = modelViewMatrix * vec4(p, 1.0);
          gl_Position = projectionMatrix * mv;
          float size = (1.6 + aSeed * 1.8) * (1.0 + uLevel * 1.4 + max(d, 0.0) * 1.2);
          gl_PointSize = size * uPx * (6.0 / -mv.z);
          vMix = clamp(d * 0.5 + 0.5, 0.0, 1.0);
          vAlpha = 0.35 + 0.65 * smoothstep(-0.4, 1.0, n.z) ;
        }`,
      fragmentShader: /* glsl */ `
        uniform vec3 uColA, uColB; uniform float uBright;
        varying float vMix; varying float vAlpha;
        void main(){
          vec2 c = gl_PointCoord - 0.5; float r = length(c);
          if (r > 0.5) discard;
          float soft = smoothstep(0.5, 0.0, r);
          vec3 col = mix(uColB, uColA, vMix) * uBright + vec3(0.25) * pow(soft, 4.0);
          gl_FragColor = vec4(col, soft * vAlpha * 0.9);
        }`,
    });
    const shell = new THREE.Points(shellGeo, shellMat);
    scene.add(shell);

    // ---------------------------------------------------------------- glowing core (fresnel)
    const coreUni = { uCol: { value: new THREE.Color("#00e5ff") }, uLevel: { value: 0 }, uTime: { value: 0 } };
    const core = new THREE.Mesh(
      new THREE.SphereGeometry(0.62, 64, 64),
      new THREE.ShaderMaterial({
        uniforms: coreUni,
        transparent: true,
        depthWrite: false,
        blending: THREE.AdditiveBlending,
        vertexShader: /* glsl */ `varying vec3 vN; varying vec3 vV; void main(){ vec4 mv = modelViewMatrix*vec4(position,1.0); vN = normalize(normalMatrix*normal); vV = normalize(-mv.xyz); gl_Position = projectionMatrix*mv; }`,
        fragmentShader: /* glsl */ `uniform vec3 uCol; uniform float uLevel, uTime; varying vec3 vN; varying vec3 vV;
          void main(){ float f = pow(1.0 - max(dot(vN, vV), 0.0), 2.2); float inner = pow(max(dot(vN, vV), 0.0), 3.0);
            vec3 c = uCol * (f * 1.6 + 0.25) + vec3(1.0) * inner * (0.55 + uLevel * 0.6);
            gl_FragColor = vec4(c, (f * 0.9 + inner * 0.8) * (0.85 + 0.15 * sin(uTime * 2.0))); }`,
      }),
    );
    scene.add(core);
    const halo = new THREE.Sprite(new THREE.SpriteMaterial({ map: glowTexture(), color: 0x00e5ff, transparent: true, blending: THREE.AdditiveBlending, depthWrite: false }));
    halo.scale.set(4.2, 4.2, 1);
    scene.add(halo);

    // ---------------------------------------------------------------- gyroscopic rings
    const rings: { mesh: THREE.Object3D; speed: THREE.Vector3 }[] = [];
    const ringMats: THREE.LineBasicMaterial[] = [];
    const makeRing = (radius: number, dashes: number, tilt: [number, number, number], speed: [number, number, number], opacity: number) => {
      const g = new THREE.BufferGeometry();
      const pts: number[] = [];
      const segs = 360;
      for (let i = 0; i <= segs; i++) {
        const a = (i / segs) * Math.PI * 2;
        const on = dashes === 0 || Math.floor((i / segs) * dashes * 2) % 2 === 0;
        if (on) pts.push(Math.cos(a) * radius, Math.sin(a) * radius, 0, Math.cos(a + (Math.PI * 2) / segs) * radius, Math.sin(a + (Math.PI * 2) / segs) * radius, 0);
      }
      g.setAttribute("position", new THREE.Float32BufferAttribute(pts, 3));
      const m = new THREE.LineBasicMaterial({ color: 0x00e5ff, transparent: true, opacity, blending: THREE.AdditiveBlending });
      ringMats.push(m);
      const line = new THREE.LineSegments(g, m);
      line.rotation.set(...tilt);
      scene.add(line);
      rings.push({ mesh: line, speed: new THREE.Vector3(...speed) });
    };
    makeRing(2.0, 0, [1.25, 0.2, 0], [0, 0, 0.25], 0.55);
    makeRing(2.22, 36, [1.9, -0.5, 0.3], [0.05, 0, -0.35], 0.4);
    makeRing(2.45, 3, [0.4, 1.2, 0], [0, 0.1, 0.18], 0.5);
    makeRing(2.75, 90, [Math.PI / 2, 0, 0], [0, 0, -0.08], 0.25);

    // ---------------------------------------------------------------- orbiting sparks
    const ORB = 36;
    const orbGeo = new THREE.BufferGeometry();
    const orbPos = new Float32Array(ORB * 3);
    orbGeo.setAttribute("position", new THREE.BufferAttribute(orbPos, 3));
    const orbMat = new THREE.PointsMaterial({ size: 0.07, color: 0x7c4dff, transparent: true, opacity: 0, blending: THREE.AdditiveBlending, depthWrite: false, map: glowTexture(), alphaTest: 0.01 });
    const sparks = new THREE.Points(orbGeo, orbMat);
    scene.add(sparks);

    // ---------------------------------------------------------------- loop
    const target = { level: 0, turb: 0.06, bright: 0.8, swirl: 0.1, sparks: 0 };
    let level = 0;
    let swirl = 0.1;
    let colA = new THREE.Color(), colB = new THREE.Color();
    let pointerX = 0, pointerY = 0;
    let lastTheme = "";
    const palette = { primary: new THREE.Color(), secondary: new THREE.Color(), accent: new THREE.Color(), warm: new THREE.Color() };
    const readPalette = () => {
      palette.primary = cssColor("--c-primary", "#00e5ff");
      palette.secondary = cssColor("--c-secondary", "#2979ff");
      palette.accent = cssColor("--c-accent", "#7c4dff");
      palette.warm = cssColor("--c-warm", "#ffb300");
      colA = palette.primary.clone(); colB = palette.secondary.clone();
    };
    readPalette();

    const onPointer = (e: PointerEvent) => { pointerX = (e.clientX / window.innerWidth - 0.5) * 2; pointerY = (e.clientY / window.innerHeight - 0.5) * 2; };
    window.addEventListener("pointermove", onPointer, { passive: true });

    const resize = () => {
      const w = el.clientWidth, h = el.clientHeight;
      if (!w || !h) return;
      renderer.setSize(w, h, false);
      camera.aspect = w / h;
      camera.updateProjectionMatrix();
    };
    const ro = new ResizeObserver(resize);
    ro.observe(el);
    resize();

    let raf = 0;
    let last = performance.now();
    let t = 0;
    const tick = () => {
      raf = requestAnimationFrame(tick);
      if (document.hidden) return;
      const now = performance.now();
      const dt = Math.min(0.05, (now - last) / 1000);
      last = now;
      const L = live.current;
      const speed = L.reduced ? 0.35 : 1;
      t += dt * speed;
      if (L.theme !== lastTheme) { lastTheme = L.theme; setTimeout(readPalette, 30); }

      const st = PHASE_STYLE[L.phase];
      let lv = 0;
      if (L.phase === "listening") lv = audioBus.micActive ? audioBus.micLevel() : (L.interim ? 0.35 + 0.25 * Math.sin(now / 90) : 0.08);
      else if (L.phase === "speaking") lv = audioBus.speechLevel(now);
      else if (L.phase === "thinking") lv = 0.12 + 0.1 * Math.sin(now / 160);
      else if (L.phase === "processing") lv = 0.2 + 0.12 * Math.sin(now / 70);
      else lv = 0.03 + 0.03 * Math.sin(now / 900);
      target.level = lv; target.turb = st.turbulence; target.bright = st.bright; target.swirl = st.swirl;
      target.sparks = L.phase === "thinking" || L.phase === "processing" ? 1 : 0;
      level += (target.level - level) * Math.min(1, dt * 14);
      swirl += (target.swirl - swirl) * Math.min(1, dt * 3);
      uniforms.uLevel.value = level;
      uniforms.uTurb.value += (target.turb - uniforms.uTurb.value) * Math.min(1, dt * 3);
      uniforms.uBright.value += (target.bright - uniforms.uBright.value) * Math.min(1, dt * 3);
      uniforms.uTime.value = t;
      coreUni.uTime.value = t;
      coreUni.uLevel.value = level;

      const want = palette[st.color];
      const wantB = st.color === "primary" ? palette.secondary : palette.primary;
      colA.lerp(want, Math.min(1, dt * 3));
      colB.lerp(wantB, Math.min(1, dt * 3));
      uniforms.uColA.value.copy(colA);
      uniforms.uColB.value.copy(colB);
      coreUni.uCol.value.copy(colA);
      (halo.material as THREE.SpriteMaterial).color.copy(colA);
      (halo.material as THREE.SpriteMaterial).opacity = 0.32 + level * 0.5;
      ringMats.forEach((m) => m.color.copy(colA));

      shell.rotation.y += dt * swirl * speed;
      shell.rotation.x = Math.sin(t * 0.2) * 0.15;
      const coreScale = 1 + level * 0.45 + Math.sin(t * 1.8) * 0.025;
      core.scale.setScalar(coreScale);
      halo.scale.setScalar(3.6 + level * 2.2);
      rings.forEach((r, i) => {
        r.mesh.rotation.x += r.speed.x * dt * speed * (1 + swirl);
        r.mesh.rotation.y += r.speed.y * dt * speed * (1 + swirl);
        r.mesh.rotation.z += r.speed.z * dt * speed * (1 + swirl * 2);
        r.mesh.scale.setScalar(1 + level * 0.08 * (i % 2 ? 1 : -0.5));
      });

      orbMat.opacity += (target.sparks * 0.95 - orbMat.opacity) * Math.min(1, dt * 4);
      orbMat.color.copy(L.phase === "processing" ? palette.warm : palette.accent);
      for (let i = 0; i < ORB; i++) {
        const a = t * (1.4 + (i % 5) * 0.25) + (i / ORB) * Math.PI * 2;
        const rad = 1.75 + 0.25 * Math.sin(i * 1.7 + t);
        const incl = (i % 3) * 0.9;
        orbPos[i * 3] = Math.cos(a) * rad;
        orbPos[i * 3 + 1] = Math.sin(a) * rad * Math.sin(incl) + Math.sin(t + i) * 0.1;
        orbPos[i * 3 + 2] = Math.sin(a) * rad * Math.cos(incl);
      }
      orbGeo.attributes.position.needsUpdate = true;

      camera.position.x += (pointerX * 0.45 - camera.position.x) * 0.04;
      camera.position.y += (-pointerY * 0.35 - camera.position.y) * 0.04;
      camera.lookAt(0, 0, 0);
      renderer.render(scene, camera);
    };
    tick();

    const onLost = (e: Event) => { e.preventDefault(); setFallback(true); };
    renderer.domElement.addEventListener("webglcontextlost", onLost);

    return () => {
      cancelAnimationFrame(raf);
      ro.disconnect();
      window.removeEventListener("pointermove", onPointer);
      renderer.domElement.removeEventListener("webglcontextlost", onLost);
      scene.traverse((o) => {
        const m = o as THREE.Mesh;
        m.geometry?.dispose?.();
        const mat = m.material as THREE.Material | THREE.Material[] | undefined;
        (Array.isArray(mat) ? mat : mat ? [mat] : []).forEach((x) => x.dispose());
      });
      renderer.dispose();
      renderer.domElement.remove();
    };
  }, []);

  return (
    <div ref={host} className={`relative ${className}`} data-testid="orb" data-phase={phase}>
      {fallback && <CssOrb phase={phase} />}
    </div>
  );
}

let glowTex: THREE.Texture | null = null;
function glowTexture() {
  if (glowTex) return glowTex;
  const c = document.createElement("canvas");
  c.width = c.height = 128;
  const g = c.getContext("2d")!;
  const grd = g.createRadialGradient(64, 64, 0, 64, 64, 64);
  grd.addColorStop(0, "rgba(255,255,255,1)");
  grd.addColorStop(0.2, "rgba(255,255,255,0.55)");
  grd.addColorStop(0.5, "rgba(255,255,255,0.12)");
  grd.addColorStop(1, "rgba(255,255,255,0)");
  g.fillStyle = grd;
  g.fillRect(0, 0, 128, 128);
  glowTex = new THREE.CanvasTexture(c);
  return glowTex;
}

/** Non-WebGL fallback so the core is never missing. */
function CssOrb({ phase }: { phase: Phase }) {
  const color = phase === "thinking" ? "var(--c-accent)" : phase === "processing" ? "var(--c-warm)" : "var(--c-primary)";
  return (
    <div className="absolute inset-0 grid place-items-center">
      <div className="relative aspect-square w-3/5 animate-pulse rounded-full" style={{ background: `radial-gradient(circle, white 0%, ${color} 25%, transparent 70%)`, boxShadow: `0 0 80px ${color}` }} />
      <div className="absolute aspect-square w-4/5 animate-spin rounded-full border border-dashed" style={{ borderColor: color, animationDuration: "12s" }} />
    </div>
  );
}
