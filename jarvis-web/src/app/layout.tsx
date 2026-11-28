import type { Metadata, Viewport } from "next";
import "@fontsource-variable/orbitron";
import "@fontsource/rajdhani/400.css";
import "@fontsource/rajdhani/500.css";
import "@fontsource/rajdhani/600.css";
import "@fontsource/rajdhani/700.css";
import "@fontsource-variable/jetbrains-mono";
import "./globals.css";
import { Shell } from "@/components/Shell";

export const metadata: Metadata = {
  title: "J.A.R.V.I.S. · AI Assistant",
  description: "A futuristic voice AI assistant powered by Google Gemini: talk in English, Hindi or Hinglish, and let JARVIS operate the site for you.",
  applicationName: "JARVIS AI",
  icons: { icon: "/icon.svg" },
};

export const viewport: Viewport = {
  themeColor: "#010409",
  width: "device-width",
  initialScale: 1,
  viewportFit: "cover",
};

export default function RootLayout({ children }: { children: React.ReactNode }) {
  return (
    <html lang="en" data-theme="arc" suppressHydrationWarning>
      <body>
        <Shell>{children}</Shell>
      </body>
    </html>
  );
}
