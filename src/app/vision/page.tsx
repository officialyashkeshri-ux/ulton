"use client";

import { useEffect, useRef, useState } from "react";
import { useJarvis } from "@/jarvis/JarvisProvider";
import { frameFromStream, imageFileToJpeg, screenShareSupported, snapshotPage } from "@/jarvis/media";
import { Btn, inputCls, Panel, useMounted } from "@/components/ui";
import { Markdown } from "@/components/Markdown";
import { ChatError } from "@/jarvis/client";

export default function VisionPage() {
  const j = useJarvis();
  const shareOk = useMounted() && screenShareSupported();
  const video = useRef<HTMLVideoElement>(null);
  const [question, setQuestion] = useState("What's on this screen? Explain it briefly.");
  const [preview, setPreview] = useState<string | null>(null);
  const [answer, setAnswer] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [drag, setDrag] = useState(false);
  const fileRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    if (video.current) video.current.srcObject = j.screenStream;
  }, [j.screenStream]);

  const run = async (getImage: () => Promise<string>, source: string) => {
    setBusy(true); setError(""); setAnswer("");
    try {
      const img = await getImage();
      setPreview(img);
      const a = await j.analyzeImage(img, question, source);
      setAnswer(a);
    } catch (e) {
      setError(e instanceof ChatError ? e.message : (e as Error).message || "Analysis failed.");
    } finally {
      setBusy(false);
    }
  };

  const onFile = (f?: File | null) => { if (f) run(() => imageFileToJpeg(f), "an uploaded image"); };

  return (
    <div className="mx-auto grid max-w-[1300px] gap-4 p-4 lg:grid-cols-2 lg:p-6">
      <div className="space-y-4">
        <Panel id="screen-share" title="SCREEN ASSISTANT">
          <p className="mb-3 text-sm text-muted">Share a screen, window or tab. JARVIS only looks when you press Analyse or ask a screen question, and the browser shows a sharing indicator the whole time.</p>
          <div className="relative mb-3 aspect-video overflow-hidden rounded-xl border border-accent/20 bg-black/50">
            {j.screenStream ? <video ref={video} autoPlay muted playsInline className="h-full w-full object-contain" /> : (
              <div className="flex h-full items-center justify-center p-6 text-center text-sm text-muted">
                {shareOk ? "Screen sharing is off." : "This browser can't share the screen (mobile browsers don't support it). Use the snapshot or image upload instead."}
              </div>
            )}
          </div>
          <div className="flex flex-wrap gap-2">
            {j.screenStream ? <Btn variant="danger" onClick={j.stopScreen}>Stop sharing</Btn> : <Btn variant="primary" disabled={!shareOk} onClick={() => j.shareScreen()}>Start screen sharing</Btn>}
            <Btn disabled={!j.screenStream || busy} onClick={() => run(() => frameFromStream(j.screenStream!), "the shared screen")}>Analyse shared screen</Btn>
            <Btn disabled={busy} onClick={() => run(() => snapshotPage(), "this website")}>Snapshot this website</Btn>
          </div>
        </Panel>

        <Panel id="image-upload" title="IMAGE ANALYSIS">
          <div
            onDragOver={(e) => { e.preventDefault(); setDrag(true); }}
            onDragLeave={() => setDrag(false)}
            onDrop={(e) => { e.preventDefault(); setDrag(false); onFile(e.dataTransfer.files?.[0]); }}
            className={`flex min-h-[140px] flex-col items-center justify-center rounded-xl border-2 border-dashed p-6 text-center transition ${drag ? "border-accent bg-accent/10" : "border-accent/25"}`}>
            <p className="text-sm text-ink">Drop an image here</p>
            <p className="mt-1 text-xs text-muted">PNG, JPEG or WebP · resized on your device before upload</p>
            <input ref={fileRef} type="file" accept="image/png,image/jpeg,image/webp" className="hidden" onChange={(e) => { onFile(e.target.files?.[0]); e.target.value = ""; }} />
            <Btn className="mt-3" disabled={busy} onClick={() => fileRef.current?.click()}>Choose image</Btn>
          </div>
        </Panel>
      </div>

      <Panel title="ANALYSIS" className="lg:sticky lg:top-4 lg:self-start">
        <label className="mb-1 block text-xs text-muted" htmlFor="vq">Question</label>
        <textarea id="vq" rows={2} value={question} onChange={(e) => setQuestion(e.target.value)} className={inputCls} />
        <div className="mt-3 flex flex-wrap gap-1.5">
          {["What's on this screen? Explain it briefly.", "Read all the visible text.", "Which button should I press to continue?", "Is anything on this page an error?"].map((q) => (
            <button key={q} onClick={() => setQuestion(q)} className="rounded-full border border-accent/25 px-2.5 py-1 text-xs text-ink hover:bg-accent/10">{q}</button>
          ))}
        </div>
        {preview && <img src={`data:image/jpeg;base64,${preview}`} alt="Analysed capture" className="mt-4 max-h-64 w-full rounded-xl border border-accent/20 object-contain" />}
        <div className="mt-4 min-h-[80px] rounded-xl bg-black/30 p-3 text-[15px] text-ink">
          {busy ? <span className="animate-pulse text-accent">Analysing…</span> : error ? <span className="text-amber-300">{error}</span> : answer ? <Markdown text={answer} /> : <span className="text-muted">The answer appears here. You can also just ask “Hey Jarvis, what’s on my screen?” from anywhere.</span>}
        </div>
        {answer && <Btn className="mt-3" onClick={() => j.testVoice(answer)}>Read aloud</Btn>}
      </Panel>
    </div>
  );
}
