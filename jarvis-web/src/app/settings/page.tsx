"use client";

import { useEffect, useState } from "react";
import { capabilities, speaker, type VoiceOption } from "@/agent/voice";
import { Chip, Panel, Toggle } from "@/components/Panel";
import { THEMES } from "@/lib/tools";
import { useJarvis } from "@/state/store";

export default function SettingsPage() {
  const s = useJarvis();
  const st = s.settings;
  const [models, setModels] = useState<string[]>([]);
  const [modelErr, setModelErr] = useState("");
  const [voices, setVoices] = useState<VoiceOption[]>([]);
  const [caps, setCaps] = useState<ReturnType<typeof capabilities> | null>(null);
  const [code, setCode] = useState(st.accessCode);

  useEffect(() => {
    setCaps(capabilities());
    const load = () => setVoices(speaker.voices());
    load();
    if ("speechSynthesis" in window) speechSynthesis.addEventListener("voiceschanged", load);
    return () => { if ("speechSynthesis" in window) speechSynthesis.removeEventListener("voiceschanged", load); };
  }, []);
  useEffect(() => {
    fetch("/api/models", { headers: st.accessCode ? { "x-jarvis-access": st.accessCode } : {} })
      .then(async (r) => { const j = await r.json(); if (!r.ok) throw new Error(j?.error?.message ?? "Unavailable"); setModels(j.models); setModelErr(""); })
      .catch((e) => setModelErr((e as Error).message));
  }, [st.accessCode]);

  const test = (text: string) => { speaker.rate = st.rate; speaker.pitch = st.pitch; speaker.voiceURI = st.voiceURI; speaker.cancel(); void speaker.speak(text); };
  const capRows: [string, boolean | undefined, string][] = [
    ["Speech recognition (Web Speech API)", caps?.recognition, "Chrome, Edge, Samsung Internet, Safari 14.1+. Not Firefox."],
    ["Speech synthesis", caps?.synthesis, "All modern browsers. Voices come from your OS."],
    ["Microphone (getUserMedia)", caps?.mic, "Needs HTTPS and your permission."],
    ["Screen sharing (getDisplayMedia)", caps?.screenShare, "Desktop browsers only. On mobile, upload a screenshot."],
    ["WebGL 3D core", caps?.webgl, "Falls back to a 2D core."],
    ["Secure context (HTTPS)", caps?.secure, "Required for microphone and screen sharing."],
  ];

  return (
    <div className="mx-auto grid max-w-6xl grid-cols-1 gap-4 lg:grid-cols-2">
      <Panel title="AI Model" section="model">
        <p className="text-dim">Flash models answer fastest for voice; Pro models reason more deeply.</p>
        <div className="mt-3 flex flex-wrap gap-2" data-testid="models">
          <Chip active={!st.model} onClick={() => s.setSettings({ model: "" })}>Server default{s.status.defaultModel ? ` (${s.status.defaultModel})` : ""}</Chip>
          {models.filter((m) => m !== s.status.defaultModel).map((m) => <Chip key={m} active={st.model === m} onClick={() => s.setSettings({ model: m })}>{m}</Chip>)}
        </div>
        {modelErr && <p className="mt-2 text-sm text-warm">Model list unavailable: {modelErr}</p>}
        <div className="mt-4">
          <p className="hud-label mb-1">Access code</p>
          <p className="mb-2 text-sm text-dim">{s.status.accessCodeRequired ? "This deployment requires an access code." : "Not required on this server."}</p>
          <form className="flex gap-2" onSubmit={(e) => { e.preventDefault(); s.setSettings({ accessCode: code.trim() }); s.notify("Access code saved.", "ok"); }}>
            <input type="password" className="field flex-1" value={code} onChange={(e) => setCode(e.target.value)} placeholder="Access code" aria-label="Access code" autoComplete="off" />
            <button className="btn-hud">Save</button>
          </form>
        </div>
      </Panel>

      <Panel title="Voice Settings" section="voice_settings">
        <label className="hud-label !text-dim" htmlFor="voice-select">Voice</label>
        <select id="voice-select" className="field mt-1" value={st.voiceURI} onChange={(e) => s.setSettings({ voiceURI: e.target.value })} data-testid="voice-select">
          <option value="">Automatic (best English / Hindi voice)</option>
          {voices.map((v) => <option key={v.uri} value={v.uri}>{v.name} · {v.lang}{v.local ? "" : " · online"}</option>)}
        </select>
        {voices.length === 0 && <p className="mt-1 text-sm text-warm">No voices reported yet. Some browsers load them after the first interaction.</p>}
        <div className="mt-4 grid gap-4 sm:grid-cols-2">
          <label className="block">
            <span className="flex justify-between"><span className="font-semibold">Speaking speed</span><span className="font-mono text-primary">{st.rate.toFixed(2)}×</span></span>
            <input type="range" min={0.5} max={2} step={0.05} value={st.rate} onChange={(e) => s.setSettings({ rate: Number(e.target.value) })} className="w-full accent-[var(--c-primary)]" aria-label="Speaking speed" data-testid="rate" />
          </label>
          <label className="block">
            <span className="flex justify-between"><span className="font-semibold">Pitch</span><span className="font-mono text-primary">{st.pitch.toFixed(2)}</span></span>
            <input type="range" min={0.5} max={1.6} step={0.05} value={st.pitch} onChange={(e) => s.setSettings({ pitch: Number(e.target.value) })} className="w-full accent-[var(--c-primary)]" aria-label="Pitch" />
          </label>
        </div>
        <div className="mt-3 flex flex-wrap gap-2">
          <button className="btn-hud" onClick={() => test("Good evening. All systems are online and ready.")}>Test English</button>
          <button className="btn-hud" onClick={() => test("नमस्ते, मैं जार्विस हूँ। मैं आपकी कैसे मदद कर सकता हूँ?")}>Test Hindi</button>
        </div>
        <p className="hud-label mb-2 mt-4">Conversation language</p>
        <div className="flex flex-wrap gap-2">
          {([["auto", "Auto"], ["en", "English"], ["hi", "हिन्दी"], ["hinglish", "Hinglish"]] as const).map(([v, l]) => <Chip key={v} active={st.language === v} onClick={() => s.setSettings({ language: v })}>{l}</Chip>)}
        </div>
      </Panel>

      <Panel title="Behaviour & Appearance" section="behaviour">
        <div className="divide-y divide-primary/10">
          <Toggle label="Continuous conversation" hint="Keep listening while the page is open and visible" checked={st.continuous} onChange={(v) => s.setSettings({ continuous: v })} />
          <Toggle label="Require “Hey Jarvis”" hint="In continuous mode, only respond when addressed" checked={st.wakeWord} onChange={(v) => s.setSettings({ wakeWord: v })} />
          <Toggle label="Voice interruption" hint="Talk over JARVIS to stop it (best with headphones)" checked={st.interruption} onChange={(v) => s.setSettings({ interruption: v })} />
          <Toggle label="Speak replies" checked={st.speakReplies} onChange={(v) => s.setSettings({ speakReplies: v })} />
          <Toggle label="Audio-reactive visuals" hint="Analyse microphone volume for the core and waveform (desktop)" checked={st.audioReactive} onChange={(v) => s.setSettings({ audioReactive: v })} />
          <Toggle label="Reduced motion" checked={st.reducedMotion} onChange={(v) => s.setSettings({ reducedMotion: v })} />
        </div>
        <p className="hud-label mb-2 mt-4">Theme</p>
        <div className="flex gap-2" data-testid="themes">
          {THEMES.map((t) => <Chip key={t} active={st.theme === t} onClick={() => s.setSettings({ theme: t })} testId={`theme-${t}`}>{t}</Chip>)}
        </div>
        <div className="mt-6 border-t border-bad/20 pt-4">
          <button className="btn-hud btn-danger" data-danger="true" onClick={() => { if (confirm("Erase all conversations, memories, notes and settings from this browser?")) s.wipeAll(); }}>Reset all data</button>
        </div>
      </Panel>

      <Panel title="Browser Support" section="browser_support">
        <ul className="space-y-2" data-testid="capabilities">
          {capRows.map(([name, ok, note]) => (
            <li key={name} className="flex items-start gap-3">
              <span className={`mt-1 font-mono text-xs ${ok === undefined ? "text-dim" : ok ? "text-ok" : "text-bad"}`}>{ok === undefined ? "…" : ok ? "✔" : "✕"}</span>
              <span><span className="font-semibold">{name}</span><span className="block text-sm text-dim">{note}</span></span>
            </li>
          ))}
        </ul>
        <p className="mt-4 text-sm text-dim">Web limitations: the microphone stops when this tab is hidden or the phone locks, so there is no true background listening on the web. On Android, Chrome&apos;s recogniser may beep between phrases. iOS Safari may need you to tap the mic for each phrase.</p>
      </Panel>
    </div>
  );
}
