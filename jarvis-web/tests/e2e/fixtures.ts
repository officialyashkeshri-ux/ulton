import { test as base, expect, type Page } from "@playwright/test";

/**
 * Headless Chromium has no working speech service, so these stubs stand in for the browser's
 * SpeechRecognition (driven by window.__sr.say / __sr.interim) and speechSynthesis
 * (records every utterance in window.__spoken). Everything above them is the real app code.
 */
const voiceStubs = () => {
  type Handler = ((e: unknown) => void) | null;
  class FakeRecognition {
    lang = ""; continuous = false; interimResults = false; maxAlternatives = 1;
    onresult: Handler = null; onerror: Handler = null; onend: (() => void) | null = null; onstart: (() => void) | null = null; onspeechstart: (() => void) | null = null;
    start() { (window as any).__sr.active = this; (window as any).__sr.starts++; setTimeout(() => this.onstart?.(), 10); }
    stop() { this.end(); }
    abort() { this.end(); }
    end() { if ((window as any).__sr.active === this) (window as any).__sr.active = null; setTimeout(() => this.onend?.(), 5); }
  }
  const emit = (text: string, isFinal: boolean) => {
    const r = (window as any).__sr.active as FakeRecognition | null;
    if (!r) return false;
    const result = Object.assign([{ transcript: text, confidence: 0.95 }], { isFinal });
    r.onresult?.({ resultIndex: 0, results: Object.assign([result], { length: 1 }) });
    if (isFinal && !r.continuous) r.end();
    return true;
  };
  (window as any).__sr = { active: null, starts: 0, say: (t: string) => emit(t, true), interim: (t: string) => emit(t, false) };
  (window as any).webkitSpeechRecognition = FakeRecognition;
  (window as any).SpeechRecognition = FakeRecognition;

  const spoken: { text: string; lang: string; rate: number; voice: string }[] = [];
  (window as any).__spoken = spoken;
  (window as any).__speakMs = 60;
  let pending: { u: any; timer: any }[] = [];
  class FakeUtterance { text: string; lang = ""; rate = 1; pitch = 1; voice: any = null; onstart: any; onend: any; onerror: any; onboundary: any; constructor(t: string) { this.text = t; } }
  const voices = [
    { voiceURI: "en-gb-male", name: "English UK Male", lang: "en-GB", localService: true, default: true },
    { voiceURI: "en-in", name: "English India", lang: "en-IN", localService: true, default: false },
    { voiceURI: "hi-in", name: "Hindi India", lang: "hi-IN", localService: true, default: false },
  ];
  const synth = {
    speaking: false,
    getVoices: () => voices,
    speak(u: any) {
      spoken.push({ text: u.text, lang: u.lang, rate: u.rate, voice: u.voice?.voiceURI ?? "" });
      const timer = setTimeout(() => {
        u.onstart?.(); u.onboundary?.({ name: "word", charLength: 4 });
        setTimeout(() => { pending = pending.filter((p) => p.u !== u); u.onend?.(); }, (window as any).__speakMs);
      }, 5);
      pending.push({ u, timer });
    },
    cancel() { (window as any).__cancelled = ((window as any).__cancelled ?? 0) + 1; const p = pending; pending = []; p.forEach(({ u, timer }) => { clearTimeout(timer); u.onerror?.({}); }); },
    addEventListener() {}, removeEventListener() {},
  };
  Object.defineProperty(window, "speechSynthesis", { value: synth, configurable: true });
  (window as any).SpeechSynthesisUtterance = FakeUtterance;
  // Fake microphone permission so getUserMedia resolves (Chromium flag also provides a fake device).
};

export const test = base.extend<{ jarvisPage: Page }>({
  jarvisPage: async ({ page, context }, use) => {
    await context.grantPermissions(["microphone"]);
    await page.addInitScript(voiceStubs);
    await page.goto("/");
    await expect(page.locator("main[data-hydrated=true]")).toBeVisible();
    await expect(page.getByTestId("link-status")).toHaveText(/GEMINI LINK/, { timeout: 15_000 });
    await use(page);
  },
});
export { expect };

export const spoken = (page: Page) => page.evaluate(() => (window as any).__spoken.map((s: { text: string }) => s.text).join(" "));
export const lastJarvis = (page: Page) => page.locator('[data-role="jarvis"]').last();
