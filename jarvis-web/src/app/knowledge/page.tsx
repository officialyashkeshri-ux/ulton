"use client";

import Link from "next/link";
import { useState } from "react";
import { Panel } from "@/components/Panel";
import { ARTICLES, searchSite } from "@/lib/siteIndex";
import { PAGES } from "@/lib/tools";

export default function KnowledgePage() {
  const [q, setQ] = useState("");
  const results = q ? searchSite(q, 12).map((r) => r.title) : null;
  const shown = results ? ARTICLES.filter((a) => results.includes(a.title)) : ARTICLES;
  return (
    <div className="mx-auto max-w-4xl space-y-4">
      <Panel title="Knowledge Base">
        <input className="field" placeholder="Search the docs… (or ask JARVIS: “search the site for privacy”)" value={q} onChange={(e) => setQ(e.target.value)} aria-label="Search knowledge base" />
      </Panel>
      <div className="grid grid-cols-1 gap-4 md:grid-cols-2">
        {shown.map((a) => (
          <article key={a.id} id={a.id} className="hud-panel p-5">
            <h2 className="font-display text-sm tracking-wider text-primary">{a.title}</h2>
            <p className="mt-2 text-ink/90">{a.body}</p>
            <Link href={PAGES[a.page].path} className="mt-3 inline-block font-mono text-[11px] uppercase tracking-widest text-dim hover:text-primary">Open {PAGES[a.page].title} →</Link>
          </article>
        ))}
        {shown.length === 0 && <p className="text-dim">No articles match “{q}”.</p>}
      </div>
    </div>
  );
}
