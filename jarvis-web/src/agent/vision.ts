"use client";

import type { InlineImage } from "@/lib/protocol";

/**
 * Holds what JARVIS is allowed to see: a screen the user chose to share (getDisplayMedia, the
 * browser shows its own permission prompt and sharing indicator) or an image they uploaded.
 * Frames are captured only when a question is asked; nothing is recorded or stored.
 */
class VisionSource {
  stream: MediaStream | null = null;
  private video: HTMLVideoElement | null = null;
  image: InlineImage | null = null;
  imagePreview: string | null = null;
  private listeners = new Set<() => void>();

  onChange(fn: () => void): () => void { this.listeners.add(fn); return () => { this.listeners.delete(fn); }; }
  private emit() { this.listeners.forEach((f) => f()); }

  get kind(): "screen" | "image" | "none" { return this.stream ? "screen" : this.image ? "image" : "none"; }

  async startScreenShare(): Promise<MediaStream> {
    if (!navigator.mediaDevices?.getDisplayMedia) throw new Error("Screen sharing isn't supported in this browser. Mobile browsers usually can't share the screen; upload a screenshot instead.");
    const stream = await navigator.mediaDevices.getDisplayMedia({ video: { frameRate: 5 }, audio: false });
    this.stopScreenShare();
    this.stream = stream;
    const video = document.createElement("video");
    video.muted = true;
    video.playsInline = true;
    video.srcObject = stream;
    await video.play().catch(() => {});
    this.video = video;
    stream.getVideoTracks()[0]?.addEventListener("ended", () => this.stopScreenShare());
    this.emit();
    return stream;
  }

  stopScreenShare() {
    this.stream?.getTracks().forEach((t) => t.stop());
    this.stream = null;
    if (this.video) { this.video.srcObject = null; this.video = null; }
    this.emit();
  }

  async setImageFile(file: File): Promise<void> {
    if (!/^image\/(png|jpe?g|webp|gif|bmp)$/i.test(file.type)) throw new Error("Please choose a PNG, JPEG, WebP, GIF or BMP image.");
    if (file.size > 25 * 1024 * 1024) throw new Error("That image is larger than 25 MB.");
    const url = URL.createObjectURL(file);
    try {
      const img = await new Promise<HTMLImageElement>((resolve, reject) => {
        const i = new Image();
        i.onload = () => resolve(i);
        i.onerror = () => reject(new Error("That file couldn't be read as an image."));
        i.src = url;
      });
      this.image = toJpeg(img, img.naturalWidth, img.naturalHeight);
      this.imagePreview = `data:image/jpeg;base64,${this.image.data}`;
      this.emit();
    } finally {
      URL.revokeObjectURL(url);
    }
  }

  clearImage() { this.image = null; this.imagePreview = null; this.emit(); }

  /** The current frame of the shared screen, or the uploaded image. */
  async capture(): Promise<InlineImage | null> {
    if (this.video && this.stream) {
      const v = this.video;
      if (v.readyState < 2) await new Promise((r) => setTimeout(r, 400));
      if (!v.videoWidth) return null;
      return toJpeg(v, v.videoWidth, v.videoHeight);
    }
    return this.image;
  }
}

function toJpeg(src: CanvasImageSource, w: number, h: number, maxSide = 1600): InlineImage {
  const scale = Math.min(1, maxSide / Math.max(w, h));
  const canvas = document.createElement("canvas");
  canvas.width = Math.max(1, Math.round(w * scale));
  canvas.height = Math.max(1, Math.round(h * scale));
  const ctx = canvas.getContext("2d")!;
  ctx.fillStyle = "#000";
  ctx.fillRect(0, 0, canvas.width, canvas.height);
  ctx.drawImage(src, 0, 0, canvas.width, canvas.height);
  return { mimeType: "image/jpeg", data: canvas.toDataURL("image/jpeg", 0.82).split(",")[1] };
}

export const vision = new VisionSource();
