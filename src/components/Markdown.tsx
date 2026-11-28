"use client";

import { Fragment, type ReactNode } from "react";

/** Tiny, safe markdown renderer (no HTML injection): code blocks, inline code, bold, italics, lists, https links. */
function inline(text: string, key: string): ReactNode[] {
  const out: ReactNode[] = [];
  const re = /(`[^`]+`|\*\*[^*]+\*\*|\*[^*\s][^*]*\*|\[[^\]]+\]\(https:\/\/[^)\s]+\)|https:\/\/[^\s)]+)/g;
  let last = 0, m: RegExpExecArray | null, i = 0;
  while ((m = re.exec(text))) {
    if (m.index > last) out.push(text.slice(last, m.index));
    const t = m[0];
    const k = `${key}-${i++}`;
    if (t.startsWith("`")) out.push(<code key={k}>{t.slice(1, -1)}</code>);
    else if (t.startsWith("**")) out.push(<strong key={k}>{t.slice(2, -2)}</strong>);
    else if (t.startsWith("*")) out.push(<em key={k}>{t.slice(1, -1)}</em>);
    else if (t.startsWith("[")) {
      const mm = /^\[([^\]]+)\]\((.+)\)$/.exec(t)!;
      out.push(<a key={k} href={mm[2]} target="_blank" rel="noopener noreferrer" className="text-accent underline">{mm[1]}</a>);
    } else out.push(<a key={k} href={t} target="_blank" rel="noopener noreferrer" className="text-accent underline break-all">{t}</a>);
    last = m.index + t.length;
  }
  if (last < text.length) out.push(text.slice(last));
  return out;
}

export function Markdown({ text }: { text: string }) {
  const blocks: ReactNode[] = [];
  const parts = text.split(/```/);
  parts.forEach((part, pi) => {
    if (pi % 2 === 1) {
      const nl = part.indexOf("\n");
      const code = nl >= 0 ? part.slice(nl + 1) : part;
      blocks.push(<CodeBlock key={`c${pi}`} code={code.replace(/\n$/, "")} />);
      return;
    }
    const lines = part.split("\n");
    let list: { ordered: boolean; items: string[] } | null = null;
    const flush = (k: string) => {
      if (!list) return;
      const items = list.items.map((it, ii) => <li key={ii}>{inline(it, `${k}-${ii}`)}</li>);
      blocks.push(list.ordered ? <ol key={k}>{items}</ol> : <ul key={k}>{items}</ul>);
      list = null;
    };
    lines.forEach((ln, li) => {
      const k = `${pi}-${li}`;
      const ul = /^\s*[-*•]\s+(.*)/.exec(ln);
      const ol = /^\s*\d+[.)]\s+(.*)/.exec(ln);
      if (ul || ol) {
        const ordered = !!ol;
        if (!list || list.ordered !== ordered) { flush(`l${k}`); list = { ordered, items: [] }; }
        list.items.push((ul ?? ol)![1]);
        return;
      }
      flush(`l${k}`);
      const h = /^#{1,4}\s+(.*)/.exec(ln);
      if (h) blocks.push(<p key={k} className="font-semibold text-accent">{inline(h[1], k)}</p>);
      else if (ln.trim()) blocks.push(<p key={k}>{inline(ln, k)}</p>);
    });
    flush(`l${pi}-end`);
  });
  return <div className="prose-jarvis break-words">{blocks.map((b, i) => <Fragment key={i}>{b}</Fragment>)}</div>;
}

function CodeBlock({ code }: { code: string }) {
  return (
    <div className="relative">
      <button onClick={() => navigator.clipboard?.writeText(code).catch(() => {})} className="absolute right-2 top-2 rounded-md border border-accent/30 px-2 py-0.5 text-[11px] text-muted hover:text-ink">Copy</button>
      <pre><code>{code}</code></pre>
    </div>
  );
}
