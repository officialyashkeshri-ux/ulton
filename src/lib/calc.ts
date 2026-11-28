// Safe arithmetic evaluator (recursive descent) — never uses eval().

const FUNCS: Record<string, (x: number) => number> = {
  sqrt: Math.sqrt, sin: Math.sin, cos: Math.cos, tan: Math.tan,
  log: Math.log10, ln: Math.log, abs: Math.abs, round: Math.round, floor: Math.floor, ceil: Math.ceil,
};
const CONSTS: Record<string, number> = { pi: Math.PI, e: Math.E };

export function normalizeExpression(input: string): string {
  return input
    .toLowerCase()
    .replace(/×|x(?=\s*[\d(])/g, "*")
    .replace(/÷/g, "/")
    .replace(/\bplus\b|\bjod\b/g, "+")
    .replace(/\bminus\b|\bghata\b/g, "-")
    .replace(/\btimes\b|\bmultiplied by\b|\bguna\b/g, "*")
    .replace(/\bdivided by\b|\bbhag\b/g, "/")
    .replace(/\bto the power of\b|\bpower\b/g, "^")
    .replace(/,/g, "");
}

export function calculate(input: string): number {
  const src = normalizeExpression(input);
  let i = 0;
  const peek = () => src[i];
  const skip = () => { while (src[i] === " ") i++; };
  const fail = (m: string): never => { throw new Error(m); };

  function number(): number {
    skip();
    const m = /^(\d+\.?\d*|\.\d+)(e[+-]?\d+)?/.exec(src.slice(i));
    if (m) { i += m[0].length; return parseFloat(m[0]); }
    const w = /^[a-z]+/.exec(src.slice(i));
    if (w) {
      i += w[0].length;
      if (w[0] in CONSTS) return CONSTS[w[0]];
      if (w[0] in FUNCS) { const arg = primary(); return FUNCS[w[0]](arg); }
      fail(`Unknown word "${w[0]}"`);
    }
    return fail("Expected a number");
  }
  function primary(): number {
    skip();
    if (peek() === "(") { i++; const v = expr(); skip(); if (peek() !== ")") fail("Missing )"); i++; return v; }
    if (peek() === "-") { i++; return -primary(); }
    if (peek() === "+") { i++; return primary(); }
    return number();
  }
  function postfix(): number {
    let v = primary();
    skip();
    while (peek() === "%") { i++; v = v / 100; skip(); }
    return v;
  }
  function power(): number {
    const base = postfix();
    skip();
    if (peek() === "^") { i++; return Math.pow(base, power()); }
    return base;
  }
  function term(): number {
    let v = power();
    for (;;) {
      skip();
      const c = peek();
      if (c === "*") { i++; v *= power(); }
      else if (c === "/") { i++; const d = power(); if (d === 0) fail("Division by zero"); v /= d; }
      else return v;
    }
  }
  function expr(): number {
    let v = term();
    for (;;) {
      skip();
      const c = peek();
      if (c === "+") { i++; v += term(); }
      else if (c === "-") { i++; v -= term(); }
      else return v;
    }
  }
  const result = expr();
  skip();
  if (i < src.length) fail(`Unexpected "${src[i]}"`);
  if (!isFinite(result)) fail("Result is not a finite number");
  return Math.round(result * 1e12) / 1e12;
}
