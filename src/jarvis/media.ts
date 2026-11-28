// Microphone level analyser (Web Audio), screen capture (getDisplayMedia) and image helpers.

export class MicAnalyser {
  private ctx: AudioContext | null = null;
  private stream: MediaStream | null = null;
  private analyser: AnalyserNode | null = null;
  private data: Uint8Array<ArrayBuffer> | null = null;
  private raf = 0;
  level = 0;
  bands: number[] = new Array(32).fill(0);

  async start(): Promise<boolean> {
    if (this.stream) return true;
    try {
      this.stream = await navigator.mediaDevices.getUserMedia({ audio: { echoCancellation: true, noiseSuppression: true } });
      const Ctx = window.AudioContext || (window as unknown as { webkitAudioContext: typeof AudioContext }).webkitAudioContext;
      this.ctx = new Ctx();
      const src = this.ctx.createMediaStreamSource(this.stream);
      this.analyser = this.ctx.createAnalyser();
      this.analyser.fftSize = 256;
      this.analyser.smoothingTimeConstant = 0.75;
      src.connect(this.analyser);
      this.data = new Uint8Array(new ArrayBuffer(this.analyser.frequencyBinCount));
      const tick = () => {
        if (!this.analyser || !this.data) return;
        this.analyser.getByteFrequencyData(this.data);
        let sum = 0;
        const n = this.data.length;
        for (let i = 0; i < n; i++) sum += this.data[i];
        this.level = Math.min(1, (sum / n / 255) * 2.6);
        const step = Math.floor(n / this.bands.length);
        for (let b = 0; b < this.bands.length; b++) this.bands[b] = this.data[b * step] / 255;
        this.raf = requestAnimationFrame(tick);
      };
      tick();
      return true;
    } catch {
      this.stop();
      return false;
    }
  }

  stop() {
    cancelAnimationFrame(this.raf);
    this.stream?.getTracks().forEach((t) => t.stop());
    this.stream = null;
    this.ctx?.close().catch(() => {});
    this.ctx = null;
    this.analyser = null;
    this.level = 0;
    this.bands.fill(0);
  }
}

export function screenShareSupported() {
  return typeof navigator !== "undefined" && !!navigator.mediaDevices && "getDisplayMedia" in navigator.mediaDevices;
}

export async function startScreenShare(): Promise<MediaStream> {
  return navigator.mediaDevices.getDisplayMedia({ video: { frameRate: 5 }, audio: false });
}

/** Grabs the current frame of a screen-share stream as a JPEG (base64, no prefix). */
export async function frameFromStream(stream: MediaStream, maxSide = 1280): Promise<string> {
  const video = document.createElement("video");
  video.muted = true;
  video.playsInline = true;
  video.srcObject = stream;
  await video.play();
  await new Promise((r) => requestAnimationFrame(() => r(null)));
  const w = video.videoWidth, h = video.videoHeight;
  if (!w || !h) throw new Error("The shared screen isn't sending frames yet.");
  const s = Math.min(1, maxSide / Math.max(w, h));
  const c = document.createElement("canvas");
  c.width = Math.round(w * s);
  c.height = Math.round(h * s);
  c.getContext("2d")!.drawImage(video, 0, 0, c.width, c.height);
  video.pause();
  video.srcObject = null;
  return c.toDataURL("image/jpeg", 0.72).split(",")[1];
}

/** Snapshot of this website (no permission needed — it is our own page). */
export async function snapshotPage(maxSide = 1280): Promise<string> {
  const { toJpeg } = await import("html-to-image");
  const el = document.body;
  const w = window.innerWidth, h = window.innerHeight;
  const scale = Math.min(1, maxSide / Math.max(w, h));
  const url = await toJpeg(el, {
    quality: 0.72,
    width: w,
    height: h,
    canvasWidth: Math.round(w * scale),
    canvasHeight: Math.round(h * scale),
    backgroundColor: "#010307",
    style: { transform: `translateY(-${window.scrollY}px)` },
    filter: (node) => !(node instanceof HTMLElement && node.dataset.noSnapshot === "true"),
    skipFonts: true,
  });
  return url.split(",")[1];
}

/** Resizes an uploaded image to a JPEG ≤ maxSide (keeps requests small). */
export async function imageFileToJpeg(file: File, maxSide = 1600): Promise<string> {
  if (!/^image\//.test(file.type)) throw new Error("Please choose an image file.");
  const bitmap = await createImageBitmap(file);
  const s = Math.min(1, maxSide / Math.max(bitmap.width, bitmap.height));
  const c = document.createElement("canvas");
  c.width = Math.round(bitmap.width * s);
  c.height = Math.round(bitmap.height * s);
  c.getContext("2d")!.drawImage(bitmap, 0, 0, c.width, c.height);
  return c.toDataURL("image/jpeg", 0.8).split(",")[1];
}

/** Short alarm beep for timers. */
export function beep(times = 3) {
  try {
    const Ctx = window.AudioContext || (window as unknown as { webkitAudioContext: typeof AudioContext }).webkitAudioContext;
    const ctx = new Ctx();
    for (let i = 0; i < times; i++) {
      const o = ctx.createOscillator();
      const g = ctx.createGain();
      o.type = "sine";
      o.frequency.value = 880;
      o.connect(g); g.connect(ctx.destination);
      const t = ctx.currentTime + i * 0.45;
      g.gain.setValueAtTime(0.0001, t);
      g.gain.exponentialRampToValueAtTime(0.3, t + 0.03);
      g.gain.exponentialRampToValueAtTime(0.0001, t + 0.35);
      o.start(t); o.stop(t + 0.4);
    }
    setTimeout(() => ctx.close().catch(() => {}), times * 500 + 200);
  } catch { /* audio unavailable */ }
}
