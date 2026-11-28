import type { Metadata, Viewport } from "next";
import "./globals.css";
import { JarvisProvider } from "@/jarvis/JarvisProvider";
import { Shell } from "@/components/Shell";

export const metadata: Metadata = {
  title: "JARVIS AI",
  description: "A futuristic voice AI assistant powered by Google Gemini — talk in English, Hindi or Hinglish.",
  icons: { icon: "/icon.svg" },
};

export const viewport: Viewport = {
  themeColor: "#010307",
  width: "device-width",
  initialScale: 1,
  viewportFit: "cover",
};

export default function RootLayout({ children }: { children: React.ReactNode }) {
  return (
    <html lang="en">
      <head>
        <link rel="preconnect" href="https://fonts.googleapis.com" />
        <link rel="preconnect" href="https://fonts.gstatic.com" crossOrigin="" />
        {/* eslint-disable-next-line @next/next/no-page-custom-font */}
        <link href="https://fonts.googleapis.com/css2?family=Orbitron:wght@500;700;800&family=Inter:wght@400;500;600&display=swap" rel="stylesheet" />
      </head>
      <body className="antialiased">
        <JarvisProvider>
          <Shell>{children}</Shell>
        </JarvisProvider>
      </body>
    </html>
  );
}
