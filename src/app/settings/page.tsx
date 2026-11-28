"use client";

import { useJarvis, type Mode } from "@/jarvis/JarvisProvider";
import { ACCENTS, type Accent } from "@/lib/tools";
import { Btn, Panel, Toggle, useMounted } from "@/components/ui";
import { isAndroid } from "@/jarvis/voice";

const LANGS = [
  ["en-IN", "English (India) — best for Hinglish"],
  ["hi-IN", "Hindi (हिन्दी)"],
  ["en-US", "English (US)"],
  ["en-GB", "English (UK)"],
];
const SWATCH: Record<Accent, string> = { cyan: "#00e5ff", blue: "#409cff", crimson: "#ff2d55", gold: "#ffc400", emerald: "#00e68c", violet: "#aa6eff" };
const MODEL_INFO: Record<string, string> = {
  "gemini-2.5-flash": "Fast and smart — recommended",
  "gemini-2.5-flash-lite": "Fastest, lowest cost",
  "gemini-2.5-pro": "Most capable, slower",
  "gemini-2.0-flash": "Previous generation",
};

export default function SettingsPage() {
  const j = useJarvis();
  const android = useMounted() && isAndroid();
  const s = j.settings;
  const voices = j.voices.filter((v) => /^(en|hi)/i.test(v.lang)).sort((a, b) => Number(!a.lang.endsWith("IN")) - Number(!b.lang.endsWith("IN")) || a.lang.localeCompare(b.lang));
  const models = j.apiStatus?.models ?? Object.keys(MODEL_INFO);

  return (
    <div className="mx-auto grid max-w-[1200px] gap-4 p-4 lg:grid-cols-2 lg:p-6">
      <Panel id="voice" title="VOICE">
        <label className="block text-xs text-muted" htmlFor="voice">Voice ({voices.length} available in this browser)</label>
        <select id="voice" value={s.voiceURI} onChange={(e) => j.updateSettings({ voiceURI: e.target.value })} className="mt-1 w-full rounded-xl border border-accent/25 bg-black/50 px-3 py-2.5 text-base text-ink">
          <option value="">Automatic (Hindi voice for Devanagari)</option>
          {voices.map((v) => <option key={v.voiceURI} value={v.voiceURI}>{v.name} — {v.lang}{v.localService ? "" : " (online)"}</option>)}
        </select>
        <div className="mt-4">
          <label className="flex justify-between text-sm"><span>Speaking speed</span><span className="tabular-nums text-accent">{s.rate.toFixed(2)}×</span></label>
          <input type="range" min={0.5} max={2} step={0.05} value={s.rate} onChange={(e) => j.updateSettings({ rate: +e.target.value })} className="w-full accent-[rgb(var(--accent))]" aria-label="Speaking speed" />
        </div>
        <div className="mt-2">
          <label className="flex justify-between text-sm"><span>Pitch</span><span className="tabular-nums text-accent">{s.pitch.toFixed(2)}</span></label>
          <input type="range" min={0.5} max={2} step={0.05} value={s.pitch} onChange={(e) => j.updateSettings({ pitch: +e.target.value })} className="w-full accent-[rgb(var(--accent))]" aria-label="Pitch" />
        </div>
        <Btn className="mt-3" onClick={() => j.testVoice()}>Test voice</Btn>
        <div className="mt-4 border-t border-white/5 pt-3">
          <Toggle label="Speak replies" hint="Read answers aloud after voice commands" checked={s.speakReplies} onChange={(v) => j.updateSettings({ speakReplies: v })} />
        </div>
      </Panel>

      <Panel title="LISTENING">
        <label className="block text-xs text-muted" htmlFor="lang">Recognition language</label>
        <select id="lang" value={s.lang} onChange={(e) => j.updateSettings({ lang: e.target.value })} className="mt-1 w-full rounded-xl border border-accent/25 bg-black/50 px-3 py-2.5 text-base text-ink">
          {LANGS.map(([v, l]) => <option key={v} value={v}>{l}</option>)}
        </select>
        <p className="mt-3 text-xs text-muted">Conversation mode</p>
        <div className="mt-1 grid grid-cols-3 gap-1.5">
          {(["push-to-talk", "continuous", "wake-word"] as Mode[]).map((m) => (
            <button key={m} onClick={() => j.updateSettings({ mode: m })} className={`min-h-[44px] rounded-lg border text-xs ${s.mode === m ? "border-accent bg-accent text-black" : "border-accent/25 text-ink"}`}>
              {m === "push-to-talk" ? "Tap to talk" : m === "continuous" ? "Continuous" : "Hey Jarvis"}
            </button>
          ))}
        </div>
        <div className="mt-3 border-t border-white/5 pt-2">
          <Toggle label="Voice interruption" hint="Speak over JARVIS to interrupt (headphones recommended)" checked={s.bargeIn} onChange={(v) => j.updateSettings({ bargeIn: v })} />
          <Toggle label="Live mic visualiser" hint={android ? "Not available on Android Chrome" : "Uses Web Audio to animate the core with your voice"} checked={s.micVisualizer && !android} onChange={(v) => j.updateSettings({ micVisualizer: v })} />
        </div>
      </Panel>

      <Panel id="model" title="AI MODEL">
        <div className="space-y-2">
          {models.map((m) => (
            <label key={m} className={`flex cursor-pointer items-center gap-3 rounded-xl border p-3 ${s.model === m ? "border-accent bg-accent/10" : "border-white/10"}`}>
              <input type="radio" name="model" checked={s.model === m} onChange={() => j.updateSettings({ model: m })} className="accent-[rgb(var(--accent))]" />
              <span><span className="block text-sm text-ink">{m}</span><span className="text-xs text-muted">{MODEL_INFO[m] ?? ""}</span></span>
            </label>
          ))}
        </div>
        <p className="mt-3 text-xs text-muted">{j.apiStatus?.geminiConfigured ? "The API key stays on the server — the browser never sees it." : "The server has no GEMINI_API_KEY yet. See the README to add it."}</p>
      </Panel>

      <Panel title="APPEARANCE">
        <p className="text-xs text-muted">Accent colour</p>
        <div className="mt-2 flex flex-wrap gap-2">
          {ACCENTS.map((a) => (
            <button key={a} onClick={() => j.updateSettings({ accent: a })} aria-label={a} aria-pressed={s.accent === a}
              className={`flex min-h-[44px] items-center gap-2 rounded-xl border px-3 text-sm capitalize ${s.accent === a ? "border-white" : "border-white/10"}`}>
              <span className="h-4 w-4 rounded-full" style={{ background: SWATCH[a], boxShadow: `0 0 10px ${SWATCH[a]}` }} />{a}
            </button>
          ))}
        </div>
        <p className="mt-4 text-xs text-muted">Background particles</p>
        <div className="mt-1 grid grid-cols-3 gap-1.5">
          {(["off", "low", "high"] as const).map((p) => (
            <button key={p} onClick={() => j.updateSettings({ particles: p })} className={`min-h-[44px] rounded-lg border text-xs capitalize ${s.particles === p ? "border-accent bg-accent text-black" : "border-accent/25 text-ink"}`}>{p}</button>
          ))}
        </div>
      </Panel>
    </div>
  );
}
