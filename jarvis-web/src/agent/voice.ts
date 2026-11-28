"use client";

import { hasDevanagari } from "@/lib/text";

// ------------------------------------------------------------------ Web Speech typings (not in lib.dom)
interface SRAlternative { transcript: string; confidence: number }
interface SRResult { isFinal: boolean; length: number; [i: number]: SRAlternative }
interface SREvent { resultIndex: number; results: { length: number; [i: number]: SRResult } }
interface SRErrorEvent { error: string; message?: string }
interface SpeechRecognitionLike {
  lang: string; continuous: boolean; interimResults: boolean; maxAlternatives: number;
  start(): void; stop(): void; abort(): void;
  onresult: ((e: SREvent) => void) | null;
  onerror: ((e: SRErrorEvent) => void) | null;
  onend: (() => void) | null;
  onstart: (() => void) | null;
  onspeechstart: (() => void) | null;
}
type SRCtor = new () => SpeechRecognitionLike;

const SR = (): SRCtor | null =>
  typeof window === "undefined" ? null : ((window as unknown as { SpeechRecognition?: SRCtor; webkitSpeechRecognition?: SRCtor }).SpeechRecognition ??
    (window as unknown as { webkitSpeechRecognition?: SRCtor }).webkitSpeechRecognition ?? null);

export const isAndroid = () => typeof navigator !== "undefined" && /Android/i.test(navigator.userAgent);

export function capabilities() {
  if (typeof window === "undefined") return { recognition: false, synthesis: false, mic: false, screenShare: false, webgl: false, secure: false };
  let webgl = false;
  try { webgl = !!document.createElement("canvas").getContext("webgl2") || !!document.createElement("canvas").getContext("webgl"); } catch { /* none */ }
  return {
    recognition: !!SR(),
    synthesis: "speechSynthesis" in window,
    mic: !!navigator.mediaDevices?.getUserMedia,
    screenShare: !!navigator.mediaDevices?.getDisplayMedia && !/Android|iPhone|iPad/i.test(navigator.userAgent),
    webgl,
    secure: window.isSecureContext,
  };
}

// ------------------------------------------------------------------ audio bus (Web Audio API)
/** Live microphone analysis for the orb and waveform, plus a decaying "speech" level for TTS. */
class AudioBus {
  private ctx: AudioContext | null = null;
  private analyser: AnalyserNode | null = null;
  private stream: MediaStream | null = null;
  private freq = new Uint8Array(0);
  private time = new Uint8Array(0);
  private speechPulse = 0;
  private lastPulseAt = 0;
  speaking = false;

  get micActive() { return !!this.analyser; }

  async startMic(): Promise<void> {
    if (this.analyser) return;
    this.stream = await navigator.mediaDevices.getUserMedia({ audio: { echoCancellation: true, noiseSuppression: true, autoGainControl: true } });
    const Ctx = window.AudioContext ?? (window as unknown as { webkitAudioContext: typeof AudioContext }).webkitAudioContext;
    this.ctx = new Ctx();
    const src = this.ctx.createMediaStreamSource(this.stream);
    this.analyser = this.ctx.createAnalyser();
    this.analyser.fftSize = 256;
    this.analyser.smoothingTimeConstant = 0.75;
    src.connect(this.analyser);
    this.freq = new Uint8Array(this.analyser.frequencyBinCount);
    this.time = new Uint8Array(this.analyser.fftSize);
  }

  stopMic() {
    this.stream?.getTracks().forEach((t) => t.stop());
    this.ctx?.close().catch(() => {});
    this.stream = null; this.ctx = null; this.analyser = null;
  }

  pulse(strength = 1) { this.speechPulse = Math.min(1, 0.55 + 0.45 * strength); this.lastPulseAt = performance.now(); }

  /** 0..1 microphone loudness (RMS). */
  micLevel(): number {
    if (!this.analyser) return 0;
    this.analyser.getByteTimeDomainData(this.time);
    let sum = 0;
    for (let i = 0; i < this.time.length; i++) { const v = (this.time[i] - 128) / 128; sum += v * v; }
    return Math.min(1, Math.sqrt(sum / this.time.length) * 4.5);
  }

  /** 0..1 level of JARVIS's own voice: browsers don't expose TTS audio, so word-boundary events drive pulses. */
  speechLevel(now = performance.now()): number {
    if (!this.speaking) return 0;
    const sinceWord = now - this.lastPulseAt;
    const decay = Math.max(0, this.speechPulse * (1 - sinceWord / 380));
    const idleWobble = 0.28 + 0.14 * Math.sin(now / 95) * Math.sin(now / 233);
    return Math.max(decay, idleWobble);
  }

  /** n frequency bands 0..1 (mic) for the waveform. */
  bands(n: number): number[] {
    const out = new Array(n).fill(0);
    if (!this.analyser) return out;
    this.analyser.getByteFrequencyData(this.freq);
    const usable = Math.floor(this.freq.length * 0.7);
    for (let i = 0; i < n; i++) {
      const start = Math.floor((i / n) * usable), end = Math.max(start + 1, Math.floor(((i + 1) / n) * usable));
      let m = 0;
      for (let j = start; j < end; j++) m = Math.max(m, this.freq[j]);
      out[i] = m / 255;
    }
    return out;
  }
}
export const audioBus = new AudioBus();

// ------------------------------------------------------------------ speech recognition
export interface ListenOptions {
  lang: string;
  continuous: boolean;
  onInterim: (text: string) => void;
  onFinal: (text: string) => void;
  onError: (code: string, message: string) => void;
  onStateChange: (active: boolean) => void;
  onSpeechStart?: () => void;
}

/**
 * Web Speech API recogniser. In continuous mode it restarts itself whenever the browser ends a
 * session (Chrome stops after silence or about a minute) for as long as the page is visible.
 * Android Chrome misbehaves with `continuous = true`, so there it runs single-shot sessions in a loop.
 */
export class Listener {
  private rec: SpeechRecognitionLike | null = null;
  private wanted = false;
  private opts: ListenOptions | null = null;
  private restarts = 0;
  private lastFinal = "";
  private suspended = false;

  get supported() { return !!SR(); }
  get active() { return this.wanted; }

  start(opts: ListenOptions) {
    const Ctor = SR();
    if (!Ctor) { opts.onError("unsupported", "This browser has no speech recognition. Use Chrome, Edge or Safari, or type instead."); return; }
    this.opts = opts;
    this.wanted = true;
    this.suspended = false;
    this.restarts = 0;
    this.spawn(Ctor);
  }

  private spawn(Ctor: SRCtor) {
    const o = this.opts!;
    const rec = new Ctor();
    rec.lang = o.lang;
    rec.continuous = o.continuous && !isAndroid();
    rec.interimResults = true;
    rec.maxAlternatives = 1;
    rec.onstart = () => o.onStateChange(true);
    rec.onspeechstart = () => o.onSpeechStart?.();
    rec.onresult = (e) => {
      let interim = "";
      for (let i = e.resultIndex; i < e.results.length; i++) {
        const r = e.results[i];
        const text = r[0]?.transcript?.trim() ?? "";
        if (!text) continue;
        if (r.isFinal) {
          // Android Chrome can repeat the previous final result; ignore exact duplicates.
          if (text !== this.lastFinal) { this.lastFinal = text; o.onFinal(text); }
          setTimeout(() => { if (this.lastFinal === text) this.lastFinal = ""; }, 1500);
        } else interim += (interim ? " " : "") + text;
      }
      o.onInterim(interim);
      this.restarts = 0;
    };
    rec.onerror = (e) => {
      const msg: Record<string, string> = {
        "not-allowed": "Microphone access was blocked. Allow it from the lock icon in the address bar, then try again.",
        "service-not-allowed": "The browser's speech service is unavailable here. Check that you're on HTTPS and using Chrome, Edge or Safari.",
        "audio-capture": "No microphone was found, or another app is using it.",
        network: "Speech recognition needs an internet connection in this browser.",
        "language-not-supported": "This browser can't recognise that language. Try English or install the language.",
      };
      if (e.error === "no-speech" || e.error === "aborted") return;
      if (e.error === "not-allowed" || e.error === "service-not-allowed" || e.error === "audio-capture") this.wanted = false;
      o.onError(e.error, msg[e.error] ?? `Speech recognition error: ${e.error}`);
    };
    rec.onend = () => {
      o.onInterim("");
      if (this.wanted && !this.suspended && o.continuous && document.visibilityState === "visible" && this.restarts < 50) {
        this.restarts++;
        setTimeout(() => { if (this.wanted && !this.suspended && this.rec === rec) this.spawn(Ctor); }, isAndroid() ? 250 : 120);
        return;
      }
      if (this.rec === rec && !this.suspended) { this.wanted = false; o.onStateChange(false); }
    };
    this.rec = rec;
    try { rec.start(); } catch { /* already started */ }
  }

  /** Temporarily stop (e.g. while JARVIS speaks without interruption enabled). */
  suspend() {
    if (!this.wanted || this.suspended) return;
    this.suspended = true;
    try { this.rec?.abort(); } catch { /* noop */ }
  }

  resume() {
    if (!this.wanted || !this.suspended) return;
    this.suspended = false;
    const Ctor = SR();
    if (Ctor) this.spawn(Ctor);
  }

  stop() {
    this.wanted = false;
    this.suspended = false;
    const r = this.rec;
    this.rec = null;
    try { r?.abort(); } catch { /* noop */ }
    this.opts?.onStateChange(false);
    this.opts?.onInterim("");
  }

  setLang(lang: string) {
    if (this.opts) this.opts.lang = lang;
  }
}

// ------------------------------------------------------------------ speech synthesis
export interface VoiceOption { uri: string; name: string; lang: string; local: boolean }

export class Speaker {
  private queue = 0;
  private listeners = new Set<(speaking: boolean) => void>();
  rate = 1;
  pitch = 1;
  voiceURI = "";
  /** Text currently being spoken (used to ignore echo picked up by the microphone). */
  current = "";

  get supported() { return typeof window !== "undefined" && "speechSynthesis" in window; }
  get speaking() { return this.queue > 0; }

  onChange(fn: (speaking: boolean) => void): () => void { this.listeners.add(fn); return () => { this.listeners.delete(fn); }; }
  private emit() { const s = this.speaking; audioBus.speaking = s; this.listeners.forEach((f) => f(s)); }

  voices(): VoiceOption[] {
    if (!this.supported) return [];
    return speechSynthesis.getVoices()
      .filter((v) => /^(en|hi)/i.test(v.lang))
      .map((v) => ({ uri: v.voiceURI, name: v.name, lang: v.lang, local: v.localService }))
      .sort((a, b) => Number(b.lang.startsWith("en-IN")) - Number(a.lang.startsWith("en-IN")) || a.lang.localeCompare(b.lang) || a.name.localeCompare(b.name));
  }

  private pickVoice(text: string): SpeechSynthesisVoice | undefined {
    const all = speechSynthesis.getVoices();
    const chosen = all.find((v) => v.voiceURI === this.voiceURI);
    if (hasDevanagari(text) && !chosen?.lang.toLowerCase().startsWith("hi")) {
      return all.find((v) => v.lang.toLowerCase().startsWith("hi")) ?? chosen;
    }
    return chosen ?? all.find((v) => v.lang === "en-GB" && /male|daniel|google uk english male/i.test(v.name)) ?? all.find((v) => v.lang.startsWith("en"));
  }

  speak(text: string): Promise<void> {
    if (!this.supported || !text.trim()) return Promise.resolve();
    return new Promise((resolve) => {
      const u = new SpeechSynthesisUtterance(text);
      const v = this.pickVoice(text);
      if (v) { u.voice = v; u.lang = v.lang; } else if (hasDevanagari(text)) u.lang = "hi-IN";
      u.rate = this.rate;
      u.pitch = this.pitch;
      let finished = false;
      const done = () => {
        if (finished) return;
        finished = true;
        this.queue = Math.max(0, this.queue - 1);
        if (!this.queue) this.current = "";
        this.emit();
        resolve();
      };
      u.onstart = () => { this.current = text; audioBus.pulse(0.8); };
      u.onboundary = (e) => { if (e.name === "word" || e.name === undefined) audioBus.pulse(Math.min(1, (e.charLength || 5) / 8)); };
      u.onend = done;
      u.onerror = done;
      this.queue++;
      this.emit();
      speechSynthesis.speak(u);
      // Safety net: some engines never fire onend.
      setTimeout(done, Math.max(6000, text.length * 160 / this.rate));
    });
  }

  cancel() {
    if (!this.supported) return;
    speechSynthesis.cancel();
    this.queue = 0;
    this.current = "";
    this.emit();
  }

  async idle(): Promise<void> {
    if (!this.speaking) return;
    await new Promise<void>((resolve) => {
      const off = this.onChange((s) => { if (!s) { off(); resolve(); } });
    });
  }
}

export const listener = new Listener();
export const speaker = new Speaker();

/** True if `heard` is mostly words JARVIS is currently saying (speaker echo, not the user). */
export function looksLikeEcho(heard: string, spoken: string): boolean {
  const h = heard.toLowerCase().split(/\s+/).filter((w) => w.length > 2);
  if (!h.length || !spoken) return false;
  const s = new Set(spoken.toLowerCase().replace(/[^\p{L}\p{N}\s]/gu, " ").split(/\s+/));
  return h.filter((w) => s.has(w)).length / h.length >= 0.6;
}
