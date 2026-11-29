"use client";

import { parseLocal } from "@/lib/localIntents";
import type { ClientTurn, GeminiPart, InlineImage, StreamEvent } from "@/lib/protocol";
import { SentenceChunker, detectWake, isStopCommand, parseAnswer, recognitionLocale, resolveLanguage, type ResolvedLanguage } from "@/lib/text";
import { toolSpec } from "@/lib/tools";
import { jarvis, newId } from "@/state/store";
import { confirmationFor, execute, type Call } from "./executor";
import { audioBus, listener, looksLikeEcho, speaker } from "./voice";

const MAX_STEPS = 6;
let runController: AbortController | null = null;
let followUpUntil = 0;
/** Whether the latest request came by voice: then questions JARVIS asks are listened for automatically. */
let voiceInitiated = false;

/** In single-shot mode the recogniser stops after each phrase; reopen it once JARVIS stops talking. */
function listenAfterSpeech() {
  if (!voiceInitiated) return;
  void speaker.idle().then(() => setTimeout(() => { if (!listener.active && voiceInitiated) void startListening(); }, 150));
}

const PHRASES = {
  listening: { en: "Yes, I'm listening.", hi: "जी, मैं सुन रहा हूँ।", hinglish: "Haan, main sun raha hoon." },
  cancelled: { en: "Okay, cancelled.", hi: "ठीक है, रद्द कर दिया।", hinglish: "Theek hai, cancel kar diya." },
  stopped: { en: "Stopped.", hi: "रोक दिया।", hinglish: "Ruk gaya." },
  noKey: {
    en: "My Gemini brain isn't connected: the server has no API key. Website commands like \"open settings\" still work.",
    hi: "मेरा Gemini कनेक्ट नहीं है, सर्वर पर API key नहीं है। \"सेटिंग्स खोलो\" जैसे कमांड अभी भी काम करेंगे।",
    hinglish: "Mera Gemini connect nahi hai, server pe API key nahi hai. \"settings kholo\" jaise commands abhi bhi chalenge.",
  },
} satisfies Record<string, Record<ResolvedLanguage, string>>;

// ------------------------------------------------------------------ speech output
function say(text: string) {
  const s = jarvis();
  if (!s.settings.speakReplies || !speaker.supported) return;
  speaker.rate = s.settings.rate;
  speaker.pitch = s.settings.pitch;
  speaker.voiceURI = s.settings.voiceURI;
  void speaker.speak(text);
}

/** Stops JARVIS talking and cancels the current request (voice interruption / Esc / stop). */
export function interrupt(reason = "interrupted") {
  speaker.cancel();
  runController?.abort();
  runController = null;
  const s = jarvis();
  s.confirmation?.resolve(false);
  if (s.phase !== "listening") s.set({ phase: listener.active ? "listening" : "idle" });
  s.log({ kind: "voice", title: `Stopped (${reason})` });
}

// ------------------------------------------------------------------ confirmations
function askConfirmation(title: string, prompt: string, detail?: string): Promise<boolean> {
  return new Promise((resolve) => {
    const id = newId();
    const finish = (yes: boolean) => {
      if (jarvis().confirmation?.id === id) jarvis().set({ confirmation: null });
      clearTimeout(timer);
      resolve(yes);
    };
    const timer = setTimeout(() => finish(false), 45_000);
    jarvis().set({ confirmation: { id, title, prompt, detail, resolve: finish } });
    say(prompt);
    followUpUntil = Date.now() + 45_000;
    listenAfterSpeech();
  });
}

// ------------------------------------------------------------------ the agent loop
async function readStream(res: Response, onEvent: (e: StreamEvent) => void, signal: AbortSignal) {
  const reader = res.body!.getReader();
  const decoder = new TextDecoder();
  let buf = "";
  while (!signal.aborted) {
    const { done, value } = await reader.read();
    if (done) break;
    buf += decoder.decode(value, { stream: true });
    let nl: number;
    while ((nl = buf.indexOf("\n")) >= 0) {
      const line = buf.slice(0, nl).trim();
      buf = buf.slice(nl + 1);
      if (line) onEvent(JSON.parse(line) as StreamEvent);
    }
  }
}

/**
 * Handles one user request end to end: understand → (Gemini) decide → confirm if sensitive →
 * execute website tools → verify → feed results back → speak the answer.
 */
export async function ask(text: string, opts: { image?: InlineImage; typed?: boolean } = {}) {
  if (opts.typed) voiceInitiated = false;
  const s0 = jarvis();
  const userText = text.trim();
  if (!userText && !opts.image) return;
  const lang = resolveLanguage(s0.settings.language, userText);

  // Pending "are you sure?" question: this utterance is the answer.
  if (s0.confirmation) {
    const ans = parseAnswer(userText);
    if (ans !== "unknown") {
      s0.addMessage({ role: "user", text: userText });
      s0.confirmation.resolve(ans === "yes");
      return;
    }
    s0.confirmation.resolve(false);
  }

  if (isStopCommand(userText)) {
    interrupt("stop command");
    s0.addMessage({ role: "system", text: PHRASES.stopped[lang] });
    return;
  }

  runController?.abort();
  speaker.cancel();
  const controller = new AbortController();
  runController = controller;
  const s = jarvis();
  s.addMessage({ role: "user", text: userText || "(image)", hasImage: !!opts.image });
  s.log({ kind: "voice", title: "Request", detail: userText.slice(0, 120) });

  // Instant website commands (work without Gemini or network).
  const local = opts.image ? null : parseLocal(userText);
  if (local) {
    const res = await execute(local, { language: lang });
    s.addMessage({ role: "action", text: `${local.name.replace(/_/g, " ")} · ${res.message}`, ok: res.ok });
    s.log({ kind: "tool", title: local.name, detail: res.message, ok: res.ok });
    s.pushTurn({ role: "user", text: userText });
    s.pushTurn({ role: "model", parts: [{ text: res.message }] });
    s.addMessage({ role: "jarvis", text: res.message });
    say(res.message);
    if (runController === controller) runController = null;
    return;
  }

  if (!s.status.configured && s.status.checked) {
    s.addMessage({ role: "jarvis", text: PHRASES.noKey[lang] });
    say(PHRASES.noKey[lang]);
    return;
  }

  s.pushTurn({ role: "user", text: userText || "What is in this image?", ...(opts.image ? { image: opts.image } : {}) });
  // The image is sent only on this request; history keeps a placeholder.
  let pendingImageTurn: ClientTurn | null = opts.image ? { role: "user", text: userText || "What is in this image?", image: opts.image } : null;

  try {
    for (let step = 0; step < MAX_STEPS; step++) {
      if (controller.signal.aborted) return;
      jarvis().set({ phase: "thinking" });
      const st = jarvis();
      const turns = st.current().turns.slice(-40);
      if (pendingImageTurn) { turns[turns.length - 1] = pendingImageTurn; pendingImageTurn = null; }

      const started = performance.now();
      const res = await fetch("/api/chat", {
        method: "POST",
        signal: controller.signal,
        headers: { "content-type": "application/json", ...(st.settings.accessCode ? { "x-jarvis-access": st.settings.accessCode } : {}) },
        body: JSON.stringify({
          turns,
          model: st.settings.model || undefined,
          language: st.settings.language,
          page: st.page,
          memories: st.settings.memoryEnabled ? st.memories.map(({ key, value }) => ({ key, value })) : [],
          localTime: new Date().toString().slice(0, 33),
        }),
      });
      if (!res.ok) {
        const json = await res.json().catch(() => ({}));
        throw new Error(json?.error?.message ?? `Server error ${res.status}`);
      }

      let messageId: string | null = null;
      let full = "";
      const calls: Call[] = [];
      let parts: GeminiPart[] = [];
      let errorMessage: string | null = null;
      const chunker = new SentenceChunker();
      let firstToken = true;

      await readStream(res, (ev) => {
        if (ev.type === "text") {
          if (firstToken) { jarvis().set({ lastLatencyMs: Math.round(performance.now() - started) }); firstToken = false; }
          full += ev.text;
          if (!messageId) messageId = jarvis().addMessage({ role: "jarvis", text: full, streaming: true });
          else jarvis().patchMessage(messageId, { text: full });
          chunker.push(ev.text).forEach(say);
        } else if (ev.type === "tool_call") {
          calls.push({ name: ev.name, args: ev.args });
        } else if (ev.type === "done") {
          parts = ev.parts;
          if (ev.model) jarvis().set({ activeModel: ev.model });
        } else if (ev.type === "error") {
          errorMessage = ev.message;
        }
      }, controller.signal);
      if (controller.signal.aborted) return;
      const rest = chunker.flush();
      if (rest) say(rest);
      if (messageId) jarvis().patchMessage(messageId, { streaming: false });
      if (errorMessage) throw new Error(errorMessage);

      jarvis().log({ kind: "ai", title: `Gemini turn ${step + 1}`, detail: calls.length ? `requested ${calls.map((c) => c.name).join(", ")}` : full.slice(0, 100), ok: true, ms: Math.round(performance.now() - started) });
      jarvis().pushTurn({ role: "model", parts: parts.length ? parts : [{ text: full }] });
      if (!calls.length) break;

      // Execute requested website tools.
      jarvis().set({ phase: "processing" });
      const responses: { name: string; response: Record<string, unknown> }[] = [];
      for (const call of calls) {
        if (controller.signal.aborted) return;
        const spec = toolSpec(call.name);
        const confirm = spec ? confirmationFor(call) : null;
        if (confirm) {
          const yes = await askConfirmation(confirm.title, confirm.prompt, confirm.detail);
          if (!yes) {
            jarvis().addMessage({ role: "action", text: `${call.name.replace(/_/g, " ")} · cancelled by you`, ok: false });
            jarvis().log({ kind: "tool", title: call.name, detail: "declined by user", ok: false });
            responses.push({ name: call.name, response: { success: false, status: "user_declined", message: "The user said no. Do not retry." } });
            continue;
          }
        }
        const t0 = performance.now();
        let result;
        try { result = await execute(call, { language: lang }); } catch (e) { result = { ok: false, message: `Error: ${(e as Error).message}` }; }
        jarvis().addMessage({ role: "action", text: `${call.name.replace(/_/g, " ")} · ${result.message}`, ok: result.ok });
        jarvis().log({ kind: "tool", title: call.name, detail: result.message, ok: result.ok, ms: Math.round(performance.now() - t0) });
        responses.push({ name: call.name, response: { success: result.ok, message: result.message, ...(result.data ? { data: result.data } : {}) } });
      }
      jarvis().pushTurn({ role: "tool", responses });
    }
  } catch (e) {
    if (controller.signal.aborted || (e as Error).name === "AbortError") return;
    const msg = (e as Error).message || "Something went wrong.";
    jarvis().addMessage({ role: "system", text: msg });
    jarvis().log({ kind: "error", title: "Request failed", detail: msg, ok: false });
    // Keep the history valid for the next request: drop a dangling user turn.
    say(msg);
  } finally {
    if (runController === controller) runController = null;
    const st = jarvis();
    if (st.phase === "thinking" || st.phase === "processing") st.set({ phase: speaker.speaking ? "speaking" : listener.active ? "listening" : "idle" });
    followUpUntil = Date.now() + 12_000;
  }
}

// ------------------------------------------------------------------ voice controller
/** Starts the microphone (must be called from a click/tap). */
export async function startListening() {
  const s = jarvis();
  if (!listener.supported) {
    s.set({ micPermission: "unsupported" });
    s.notify("This browser doesn't support speech recognition. Use Chrome, Edge or Safari, or type your message.", "warn");
    return;
  }
  // Mic analyser for audio-reactive visuals (desktop). On Android, Chrome's recogniser and
  // getUserMedia fight over the microphone, so visuals use recogniser events instead.
  if (s.settings.audioReactive && !/Android/i.test(navigator.userAgent)) {
    try {
      // The analyser only drives visuals: never let a stalled getUserMedia block listening.
      await Promise.race([audioBus.startMic(), new Promise((_, reject) => setTimeout(() => reject(new Error("mic analyser timeout")), 4000))]);
      s.set({ micPermission: "granted" });
    } catch (e) {
      const denied = (e as DOMException).name === "NotAllowedError";
      s.set({ micPermission: denied ? "denied" : s.micPermission });
      if (denied) { s.notify("Microphone permission was denied. Allow it from the lock icon in the address bar.", "warn"); return; }
    }
  }
  speaker.cancel();
  followUpUntil = Date.now() + 15_000;
  listener.start({
    lang: recognitionLocale(s.settings.language),
    continuous: s.settings.continuous,
    onStateChange: (active) => {
      const st = jarvis();
      st.set({ listeningActive: active, ...(active ? { micPermission: "granted" } : {}) });
      if (active && st.phase === "idle") st.set({ phase: "listening" });
      if (!active && st.phase === "listening") st.set({ phase: "idle", interim: "" });
      if (!active && !speaker.speaking) audioBus.stopMic();
    },
    onSpeechStart: () => audioBus.pulse(0.6),
    onInterim: (t) => {
      jarvis().set({ interim: t });
      // Voice interruption: the user talks over JARVIS.
      const st = jarvis();
      if (t && speaker.speaking && st.settings.interruption && t.split(" ").length >= 2 && !looksLikeEcho(t, speaker.current)) interrupt("voice");
    },
    onFinal: (t) => handleHeard(t),
    onError: (code, message) => {
      const st = jarvis();
      if (code === "not-allowed" || code === "service-not-allowed") st.set({ micPermission: "denied" });
      st.notify(message, "warn");
      st.log({ kind: "error", title: `Speech: ${code}`, detail: message, ok: false });
    },
  });
}

export function stopListening() {
  voiceInitiated = false;
  listener.stop();
  audioBus.stopMic();
  jarvis().set({ interim: "", listeningActive: false, phase: speaker.speaking ? "speaking" : "idle" });
}

/** A final transcript from the microphone. */
export function handleHeard(raw: string) {
  voiceInitiated = true;
  const s = jarvis();
  s.set({ interim: "" });
  const text = raw.trim();
  if (!text) return;
  if (speaker.speaking && looksLikeEcho(text, speaker.current)) return; // our own voice
  if (s.confirmation) { void ask(text); return; }

  if (s.settings.continuous && s.settings.wakeWord && Date.now() > followUpUntil) {
    const command = detectWake(text);
    if (command === null) return; // not addressed to JARVIS
    if (!command) {
      const lang = resolveLanguage(s.settings.language, text);
      s.addMessage({ role: "user", text });
      s.addMessage({ role: "jarvis", text: PHRASES.listening[lang] });
      say(PHRASES.listening[lang]);
      followUpUntil = Date.now() + 15_000;
      listenAfterSpeech();
      return;
    }
    void ask(command);
    return;
  }
  const afterWake = detectWake(text);
  if (afterWake === "") {
    const lang = resolveLanguage(s.settings.language, text);
    s.addMessage({ role: "user", text });
    s.addMessage({ role: "jarvis", text: PHRASES.listening[lang] });
    say(PHRASES.listening[lang]);
    followUpUntil = Date.now() + 15_000;
    listenAfterSpeech();
    return;
  }
  void ask(afterWake ?? text);
}

/** Keeps listening paused while JARVIS talks (unless interruption is on), then resumes. */
export function wireSpeakingState() {
  return speaker.onChange((speaking) => {
    const s = jarvis();
    if (speaking) {
      s.set({ phase: "speaking" });
      if (!s.settings.interruption) listener.suspend();
    } else {
      if (s.phase === "speaking") s.set({ phase: listener.active ? "listening" : "idle" });
      listener.resume();
      followUpUntil = Math.max(followUpUntil, Date.now() + 12_000);
    }
  });
}

export const _test = { setFollowUp: (t: number) => { followUpUntil = t; } };
