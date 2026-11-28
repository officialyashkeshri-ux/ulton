// Web Speech API wrappers: speech recognition (STT) and a sentence-queued speech synthesiser (TTS).

/* eslint-disable @typescript-eslint/no-explicit-any */
type AnyRecognition = any;

export function getRecognitionCtor(): (new () => AnyRecognition) | null {
  if (typeof window === "undefined") return null;
  const w = window as any;
  return w.SpeechRecognition || w.webkitSpeechRecognition || null;
}

export const isAndroid = () => typeof navigator !== "undefined" && /Android/i.test(navigator.userAgent);
export const isIOS = () => typeof navigator !== "undefined" && /iPhone|iPad|iPod/i.test(navigator.userAgent);

export interface ListenerHandlers {
  onStart?: () => void;
  onPartial?: (text: string) => void;
  onFinal: (text: string) => void;
  onError?: (code: string, message: string) => void;
  onEnd?: () => void;
}

export function describeSpeechError(code: string): string {
  switch (code) {
    case "not-allowed":
    case "service-not-allowed":
      return "Microphone access was blocked. Allow it from the lock icon in the address bar.";
    case "no-speech":
      return "I didn't hear anything.";
    case "audio-capture":
      return "No microphone was found.";
    case "network":
      return "Speech recognition needs an internet connection in this browser.";
    case "language-not-supported":
      return "This browser can't recognise that language.";
    case "aborted":
      return "";
    default:
      return `Speech recognition error: ${code}.`;
  }
}

/** One recognition session. Create a new one each time listening starts. */
export class SpeechListener {
  private rec: AnyRecognition | null = null;
  active = false;

  start(lang: string, continuous: boolean, h: ListenerHandlers): boolean {
    const Ctor = getRecognitionCtor();
    if (!Ctor) {
      h.onError?.("unsupported", "This browser doesn't support speech recognition. Use Chrome or Edge, or type instead.");
      return false;
    }
    this.stop(true);
    const rec = new Ctor();
    rec.lang = lang;
    rec.continuous = continuous;
    rec.interimResults = true;
    rec.maxAlternatives = 1;
    rec.onstart = () => { this.active = true; h.onStart?.(); };
    rec.onresult = (e: any) => {
      let interim = "";
      for (let i = e.resultIndex; i < e.results.length; i++) {
        const r = e.results[i];
        const t = r[0]?.transcript ?? "";
        if (r.isFinal) { if (t.trim()) h.onFinal(t.trim()); }
        else interim += t;
      }
      if (interim) h.onPartial?.(interim);
    };
    rec.onerror = (e: any) => h.onError?.(e.error, describeSpeechError(e.error));
    rec.onend = () => {
      this.active = false;
      if (this.rec === rec) this.rec = null;
      h.onEnd?.();
    };
    this.rec = rec;
    try {
      rec.start();
      return true;
    } catch {
      this.rec = null;
      return false;
    }
  }

  stop(abort = false) {
    const r = this.rec;
    if (!r) return;
    this.rec = null;
    try { abort ? r.abort() : r.stop(); } catch { /* already stopped */ }
    this.active = false;
  }
}

/** Removes markdown & code so replies sound natural. */
export function speakable(text: string): string {
  return text
    .replace(/```[\s\S]*?```/g, " I've put the code on screen. ")
    .replace(/`([^`]+)`/g, "$1")
    .replace(/\[([^\]]+)\]\([^)]+\)/g, "$1")
    .replace(/https?:\/\/\S+/g, " the link on screen ")
    .replace(/[*_#>|~]+/g, " ")
    .replace(/\s+/g, " ")
    .trim();
}

const SENTENCE_END = /([.!?।]+["')\]]?\s+|\n+)/;

/**
 * Queues speech sentence-by-sentence so JARVIS starts talking while Gemini is still streaming,
 * and avoids Chrome's cut-off on long utterances.
 */
export class Speaker {
  private buffer = "";
  private queue: string[] = [];
  private speaking = false;
  private inCodeBlock = false;
  private generation = 0;
  rate = 1;
  pitch = 1;
  voiceURI = "";
  onStateChange?: (speaking: boolean) => void;
  onBoundary?: () => void;
  /** Called when the queue is fully spoken (and the stream is finished). */
  onIdle?: () => void;
  private streamOpen = false;

  static supported() {
    return typeof window !== "undefined" && "speechSynthesis" in window;
  }

  static voices(): SpeechSynthesisVoice[] {
    if (!Speaker.supported()) return [];
    return window.speechSynthesis.getVoices();
  }

  get isSpeaking() { return this.speaking || this.queue.length > 0; }

  beginStream() {
    this.streamOpen = true;
    this.buffer = "";
    this.inCodeBlock = false;
  }

  /** Feed streamed text; complete sentences are queued immediately. */
  feed(delta: string) {
    this.buffer += delta;
    // Skip code blocks entirely while streaming
    for (;;) {
      if (this.inCodeBlock) {
        const end = this.buffer.indexOf("```");
        if (end < 0) return;
        this.buffer = this.buffer.slice(end + 3);
        this.inCodeBlock = false;
        this.enqueue("I've put the code on screen.");
        continue;
      }
      const start = this.buffer.indexOf("```");
      const head = start >= 0 ? this.buffer.slice(0, start) : this.buffer;
      const m = SENTENCE_END.exec(head);
      if (m) {
        const cut = m.index + m[0].length;
        this.enqueue(head.slice(0, cut));
        this.buffer = this.buffer.slice(cut);
        continue;
      }
      if (start >= 0) {
        this.enqueue(head);
        this.buffer = this.buffer.slice(start + 3);
        this.inCodeBlock = true;
        continue;
      }
      return;
    }
  }

  endStream() {
    this.streamOpen = false;
    if (!this.inCodeBlock && this.buffer.trim()) this.enqueue(this.buffer);
    this.buffer = "";
    if (!this.isSpeaking) this.onIdle?.();
  }

  say(text: string) {
    this.cancel();
    this.beginStream();
    this.feed(text + " ");
    this.endStream();
  }

  private enqueue(raw: string) {
    const t = speakable(raw);
    if (!t) return;
    this.queue.push(t);
    if (!this.speaking) this.next();
  }

  private next() {
    if (!Speaker.supported()) { this.queue = []; return; }
    const text = this.queue.shift();
    if (!text) {
      this.setSpeaking(false);
      if (!this.streamOpen) this.onIdle?.();
      return;
    }
    const gen = this.generation;
    const u = new SpeechSynthesisUtterance(text);
    const voices = Speaker.voices();
    const devanagari = /[ऀ-ॿ]/.test(text);
    let voice = voices.find((v) => v.voiceURI === this.voiceURI);
    if (devanagari && (!voice || !voice.lang.toLowerCase().startsWith("hi"))) {
      voice = voices.find((v) => v.lang.toLowerCase().startsWith("hi")) ?? voice;
    }
    if (voice) { u.voice = voice; u.lang = voice.lang; }
    else u.lang = devanagari ? "hi-IN" : "en-IN";
    u.rate = this.rate;
    u.pitch = this.pitch;
    u.onstart = () => this.setSpeaking(true);
    u.onboundary = () => this.onBoundary?.();
    const done = () => { if (gen === this.generation) this.next(); };
    u.onend = done;
    u.onerror = done;
    this.setSpeaking(true);
    window.speechSynthesis.speak(u);
  }

  private setSpeaking(v: boolean) {
    if (this.speaking !== v) {
      this.speaking = v;
      this.onStateChange?.(v);
    }
  }

  /** Stops immediately; the idle callback is NOT fired (so an interruption never re-opens the mic by itself). */
  cancel() {
    this.generation++;
    this.queue = [];
    this.buffer = "";
    this.streamOpen = false;
    if (Speaker.supported()) window.speechSynthesis.cancel();
    this.setSpeaking(false);
  }
}

const YES = /^(yes|yeah|yep|yup|sure|ok|okay|confirm|do it|go ahead|haan|haa|han|ha|ji|ji haan|bilkul|theek hai|thik hai|kar do|हाँ|हां|जी|ठीक है)([\s,.!]|$)/i;
const NO = /^(no|nope|nah|cancel|don'?t|stop|nahi|nahin|mat|rehne do|नहीं|ना|रहने दो)([\s,.!]|$)/i;
export const isYes = (t: string) => YES.test(t.trim());
export const isNo = (t: string) => NO.test(t.trim());
