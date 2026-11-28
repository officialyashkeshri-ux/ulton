"use client";

import { useJarvis } from "@/jarvis/JarvisProvider";
import { Panel } from "@/components/ui";

const GROUPS: { title: string; items: string[] }[] = [
  { title: "Conversation", items: ["Hey Jarvis", "What can you do?", "Explain black holes simply", "Write a Python function to reverse a string", "Mujhe ek chhota motivational quote do", "मुझे आज के लिए एक प्लान बनाओ"] },
  { title: "Website control", items: ["Open settings", "Go to the tools page", "Change the theme to crimson", "Turn particles low", "Search the site for screen sharing", "Open the activity monitor", "Scroll down"] },
  { title: "Tools", items: ["Set a timer for 5 minutes", "What is 18% of 4250?", "Convert 10 miles to km", "Take a note: buy milk", "10 minute ka timer lagao"] },
  { title: "Forms & memory", items: ["Fill the contact form with name Yash, email yash@example.com and message Hello", "Submit the contact form", "Remember that I prefer Hinglish replies", "What do you remember about me?", "Forget my Hinglish preference"] },
  { title: "Vision", items: ["What's on my screen?", "Explain this page", "Find the button to change the voice"] },
  { title: "Voice", items: ["Speak a bit faster", "Switch to continuous mode", "Stop", "Ruko"] },
];

const LIMITS = [
  ["Voice input", "Uses the browser's Web Speech API. Works in Chrome and Edge (desktop and Android). Safari has partial support; Firefox has none — type instead."],
  ["Internet", "Chrome sends speech to Google's servers for recognition, so voice input needs a connection."],
  ["Background listening", "Browsers pause the microphone when the tab is hidden or the phone is locked. Continuous and Hey Jarvis modes resume when you come back."],
  ["Voice interruption", "Speak while JARVIS is talking (Continuous / Hey Jarvis modes) to interrupt. Works best with headphones; on speakers JARVIS may hear itself. Tapping the core always interrupts."],
  ["Android", "On Android, Chrome may beep each time listening restarts, and the live mic visualiser is disabled because the microphone can't be shared."],
  ["Screen sharing", "Needs a desktop browser (Chrome, Edge, Firefox). Mobile browsers can't share the screen — use “snapshot this website” or upload a screenshot instead."],
  ["Website control", "JARVIS can only control this website, not other tabs or apps. Opening links needs a confirmation tap so the browser allows the pop-up."],
];

export default function CommandsPage() {
  const j = useJarvis();
  return (
    <div className="mx-auto max-w-[1300px] space-y-4 p-4 lg:p-6">
      <Panel id="command-center" title="VOICE COMMAND CENTER">
        <p className="mb-4 text-sm text-muted">Tap any command to run it (with a spoken reply), or say it out loud.</p>
        <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-3">
          {GROUPS.map((g) => (
            <div key={g.title}>
              <h3 className="mb-2 text-xs font-semibold uppercase tracking-wider text-ink/80">{g.title}</h3>
              <div className="flex flex-wrap gap-1.5">
                {g.items.map((c) => (
                  <button key={c} onClick={() => j.sendText(c, { speak: true })} className="rounded-lg border border-accent/25 bg-black/30 px-2.5 py-1.5 text-left text-[13px] text-ink hover:bg-accent/10">{c}</button>
                ))}
              </div>
            </div>
          ))}
        </div>
      </Panel>

      <Panel id="activity" title="AI ACTIVITY MONITOR" action={<span className="text-xs text-muted">{j.activity.length} events</span>}>
        {j.activity.length === 0 ? <p className="text-sm text-muted">Nothing yet — events appear as JARVIS listens, thinks and acts.</p> : (
          <div className="max-h-[420px] overflow-auto">
            <table className="w-full text-left text-sm">
              <thead className="sticky top-0 bg-panel text-xs uppercase tracking-wider text-muted">
                <tr><th className="py-2 pr-3 font-medium">Time</th><th className="pr-3 font-medium">Type</th><th className="pr-3 font-medium">Detail</th><th className="text-right font-medium">ms</th></tr>
              </thead>
              <tbody>
                {[...j.activity].reverse().map((a) => (
                  <tr key={a.id} className="border-t border-white/5">
                    <td className="whitespace-nowrap py-1.5 pr-3 font-mono text-xs text-muted">{new Date(a.ts).toLocaleTimeString()}</td>
                    <td className={`pr-3 font-mono text-xs uppercase ${a.ok === false ? "text-amber-300" : "text-accent"}`}>{a.kind}</td>
                    <td className="pr-3 text-ink/90 [overflow-wrap:anywhere]">{a.detail}</td>
                    <td className="text-right font-mono text-xs tabular-nums text-muted">{a.ms ?? ""}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Panel>

      <Panel id="help" title="BROWSER LIMITS — HONESTLY">
        <dl className="grid gap-3 md:grid-cols-2">
          {LIMITS.map(([k, v]) => (
            <div key={k} className="rounded-xl border border-white/5 bg-black/20 p-3">
              <dt className="text-sm font-semibold text-ink">{k}</dt>
              <dd className="mt-1 text-sm text-muted">{v}</dd>
            </div>
          ))}
        </dl>
      </Panel>
    </div>
  );
}
