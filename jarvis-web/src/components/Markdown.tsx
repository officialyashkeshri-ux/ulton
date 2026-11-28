import { Fragment, type ReactNode } from "react";

/**
 * Minimal, safe markdown for chat replies: code blocks, inline code, bold, italics, lists,
 * headings and links. Renders React elements only (never raw HTML), so model output
 * can't inject markup.
 */
export function Markdown({ text }: { text: string }) {
  const blocks: ReactNode[] = [];
  const parts = text.split(/```/);
  parts.forEach((part, i) => {
    if (i % 2 === 1) {
      const nl = part.indexOf("\n");
      const code = nl >= 0 ? part.slice(nl + 1) : part;
      blocks.push(<pre key={`c${i}`}><code>{code.replace(/\n$/, "")}</code></pre>);
      return;
    }
    let list: { ordered: boolean; items: string[] } | null = null;
    const flush = (k: string) => {
      if (!list) return;
      const Tag = list.ordered ? "ol" : "ul";
      blocks.push(<Tag key={k}>{list.items.map((it, j) => <li key={j}>{inline(it)}</li>)}</Tag>);
      list = null;
    };
    part.split("\n").forEach((line, j) => {
      const key = `${i}-${j}`;
      const ul = /^\s*[-*•]\s+(.*)/.exec(line);
      const ol = /^\s*\d+[.)]\s+(.*)/.exec(line);
      if (ul || ol) {
        const ordered = !!ol;
        if (!list || list.ordered !== ordered) { flush(`l${key}`); list = { ordered, items: [] }; }
        list.items.push((ul ?? ol)![1]);
        return;
      }
      flush(`l${key}`);
      const h = /^#{1,6}\s+(.*)/.exec(line);
      if (h) blocks.push(<p key={key} className="font-display text-sm tracking-wider text-primary">{inline(h[1])}</p>);
      else if (line.trim()) blocks.push(<p key={key}>{inline(line)}</p>);
    });
    flush(`end${i}`);
  });
  return <div className="prose-jarvis space-y-1.5 break-words">{blocks}</div>;
}

function inline(s: string): ReactNode {
  const out: ReactNode[] = [];
  const re = /(`[^`]+`|\*\*[^*]+\*\*|\*[^*]+\*|\[[^\]]+]\((https?:\/\/[^)\s]+)\))/g;
  let last = 0;
  let m: RegExpExecArray | null;
  let k = 0;
  while ((m = re.exec(s))) {
    if (m.index > last) out.push(s.slice(last, m.index));
    const t = m[0];
    if (t.startsWith("`")) out.push(<code key={k++}>{t.slice(1, -1)}</code>);
    else if (t.startsWith("**")) out.push(<strong key={k++}>{t.slice(2, -2)}</strong>);
    else if (t.startsWith("[")) {
      const label = t.slice(1, t.indexOf("]"));
      out.push(<a key={k++} href={m[2]} target="_blank" rel="noopener noreferrer" className="text-primary underline underline-offset-2">{label}</a>);
    } else out.push(<em key={k++}>{t.slice(1, -1)}</em>);
    last = m.index + t.length;
  }
  if (last < s.length) out.push(s.slice(last));
  return <Fragment>{out}</Fragment>;
}
