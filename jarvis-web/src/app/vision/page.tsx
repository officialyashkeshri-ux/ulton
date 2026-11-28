"use client";

import { useEffect, useRef, useState } from "react";
import { ask } from "@/agent/agent";
import { readPage } from "@/agent/executor";
import { vision } from "@/agent/vision";
import { Panel } from "@/components/Panel";
import { useJarvis } from "@/state/store";

export default function VisionPage() {
  const [, force] = useState(0);
  const [error, setError] = useState("");
  const [question, setQuestion] = useState("What is on this screen? Explain it briefly.");
  const [supported, setSupported] = useState(true);
  const preview = useRef<HTMLVideoElement>(null);
  const status = useJarvis((s) => s.status);
  const phase = useJarvis((s) => s.phase);

  useEffect(() => {
    setSupported(!!navigator.mediaDevices?.getDisplayMedia && !/Android|iPhone|iPad/i.test(navigator.userAgent));
    return vision.onChange(() => force((n) => n + 1));
  }, []);
  useEffect(() => { if (preview.current) preview.current.srcObject = vision.stream; });

  const share = async () => {
    setError("");
    try { await vision.startScreenShare(); }
    catch (e) { setError((e as Error).name === "NotAllowedError" ? "Screen sharing was cancelled or blocked." : (e as Error).message); }
  };
  const askAbout = async () => {
    setError("");
    const img = await vision.capture();
    if (!img) return setError("Share a screen or upload an image first.");
    void ask(question, { image: img });
  };

  return (
    <div className="mx-auto grid max-w-6xl grid-cols-1 gap-4 lg:grid-cols-[1.3fr_1fr]">
      <Panel title="Vision Lab" section="screen_share">
        <div className="relative grid aspect-video place-items-center overflow-hidden rounded-xl border border-primary/20 bg-black/50">
          {vision.stream ? (
            <video ref={preview} autoPlay muted playsInline className="h-full w-full object-contain" data-testid="screen-preview" />
          ) : vision.imagePreview ? (
            // eslint-disable-next-line @next/next/no-img-element
            <img src={vision.imagePreview} alt="Uploaded image for JARVIS" className="h-full w-full object-contain" data-testid="image-preview" />
          ) : (
            <p className="px-6 text-center text-dim">Nothing shared. JARVIS can only see what you explicitly share here, and only when you ask a question.</p>
          )}
          {vision.stream && <span className="absolute left-3 top-3 rounded-full bg-bad/80 px-2 py-0.5 font-mono text-[10px] tracking-widest text-white">● SHARING</span>}
        </div>
        <div className="mt-3 flex flex-wrap gap-2">
          {vision.stream
            ? <button className="btn-hud btn-danger" onClick={() => vision.stopScreenShare()}>Stop sharing</button>
            : <button className="btn-hud" onClick={share} disabled={!supported} data-testid="share-screen">Share screen</button>}
          <label className="btn-hud cursor-pointer" data-section="image_upload">
            Upload image
            <input type="file" accept="image/*" className="sr-only" data-testid="image-input" onChange={async (e) => {
              const f = e.target.files?.[0];
              if (!f) return;
              try { await vision.setImageFile(f); setError(""); } catch (err) { setError((err as Error).message); }
              e.target.value = "";
            }} />
          </label>
          {vision.image && <button className="btn-hud" onClick={() => vision.clearImage()}>Remove image</button>}
        </div>
        {!supported && <p className="mt-2 text-sm text-warm">Screen sharing isn&apos;t available in this browser (mobile browsers don&apos;t support it). Take a screenshot and upload it instead.</p>}
        <form className="mt-4 flex gap-2" onSubmit={(e) => { e.preventDefault(); void askAbout(); }}>
          <input className="field flex-1" value={question} onChange={(e) => setQuestion(e.target.value)} aria-label="Question about the image" />
          <button className="btn-hud btn-solid" disabled={vision.kind === "none" || !status.configured || phase === "thinking"} data-testid="ask-vision">Ask</button>
        </form>
        {error && <p className="mt-2 text-sm text-bad" role="alert">{error}</p>}
        <p className="mt-3 text-sm text-dim">Tip: share a screen, then just say “what am I looking at?” or “where is the settings button?”. JARVIS captures one frame only when you ask.</p>
      </Panel>
      <div className="space-y-4">
        <Panel title="Explain this website">
          <p className="text-dim">JARVIS can read this site&apos;s own pages directly (no screen sharing needed): headings, text and every button or link.</p>
          <button className="btn-hud mt-3" onClick={() => void ask("Read the current page and explain what I can do here.")}>Explain current page</button>
          <details className="mt-3">
            <summary className="cursor-pointer font-mono text-[11px] uppercase tracking-widest text-dim">Preview what JARVIS reads</summary>
            <pre className="mt-2 max-h-64 overflow-auto whitespace-pre-wrap rounded-xl bg-black/40 p-3 font-mono text-[11px] text-dim">{typeof document !== "undefined" ? JSON.stringify(readPageSafe(), null, 1) : ""}</pre>
          </details>
        </Panel>
        <Panel title="Privacy">
          <ul className="list-disc space-y-1 pl-5 text-dim">
            <li>The browser asks permission and shows its sharing indicator.</li>
            <li>Frames are sent to Gemini only when you ask, then discarded.</li>
            <li>JARVIS never turns on your camera.</li>
            <li>Stop sharing any time with the button or the browser bar.</li>
          </ul>
        </Panel>
      </div>
    </div>
  );
}

function readPageSafe() {
  try { const r = readPage(); return { headings: r.headings, elements: r.elements.slice(0, 15) }; } catch { return {}; }
}
