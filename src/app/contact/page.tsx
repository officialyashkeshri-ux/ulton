"use client";

import { useState } from "react";
import { useJarvis } from "@/jarvis/JarvisProvider";
import { Btn, inputCls, Panel } from "@/components/ui";

export default function ContactPage() {
  const j = useJarvis();
  const [msg, setMsg] = useState<{ ok: boolean; text: string } | null>(null);
  const f = j.form;
  return (
    <div className="mx-auto grid max-w-[1100px] gap-4 p-4 lg:grid-cols-[minmax(0,1fr)_340px] lg:p-6">
      <Panel id="contact-form" title="CONTACT FORM">
        <p className="mb-4 text-sm text-muted">Fill it yourself or say “Fill the contact form with …”. JARVIS always asks before filling or submitting.</p>
        <form className="space-y-3" onSubmit={(e) => { e.preventDefault(); const r = j.submitForm(); setMsg({ ok: r.ok, text: r.message }); }}>
          <div className="grid gap-3 sm:grid-cols-2">
            <label className="block"><span className="mb-1 block text-xs text-muted">Name *</span><input value={f.name} onChange={(e) => j.setForm({ name: e.target.value })} className={inputCls} autoComplete="name" /></label>
            <label className="block"><span className="mb-1 block text-xs text-muted">Email *</span><input type="email" value={f.email} onChange={(e) => j.setForm({ email: e.target.value })} className={inputCls} autoComplete="email" /></label>
          </div>
          <label className="block"><span className="mb-1 block text-xs text-muted">Subject</span><input value={f.subject} onChange={(e) => j.setForm({ subject: e.target.value })} className={inputCls} /></label>
          <label className="block"><span className="mb-1 block text-xs text-muted">Message *</span><textarea rows={6} value={f.message} onChange={(e) => j.setForm({ message: e.target.value })} className={inputCls} /></label>
          <div className="flex flex-wrap items-center gap-3">
            <Btn type="submit" variant="primary">Submit</Btn>
            <Btn onClick={() => j.setForm({ name: "", email: "", subject: "", message: "" })}>Clear</Btn>
            {msg && <span className={`text-sm ${msg.ok ? "text-emerald-300" : "text-amber-300"}`}>{msg.text}</span>}
          </div>
        </form>
        <p className="mt-4 text-xs text-muted">This site has no email server configured, so submissions are saved to the outbox on this device. Connect an email or CRM API in <code>/api</code> to send them for real.</p>
      </Panel>
      <Panel title={`OUTBOX (${j.submissions.length})`}>
        {j.submissions.length === 0 && <p className="text-sm text-muted">No submissions yet.</p>}
        <ul className="space-y-2">
          {j.submissions.map((s) => (
            <li key={s.id} className="rounded-xl bg-black/30 p-3 text-sm">
              <p className="font-medium text-ink">{s.subject || "(no subject)"}</p>
              <p className="text-xs text-muted">{s.name} · {s.email} · {new Date(s.ts).toLocaleString()}</p>
              <p className="mt-1 line-clamp-3 text-ink/80">{s.message}</p>
            </li>
          ))}
        </ul>
      </Panel>
    </div>
  );
}
