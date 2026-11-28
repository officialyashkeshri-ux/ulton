/**
 * Safe arithmetic evaluator (recursive descent). No eval / Function: only numbers,
 * + - * / % ^, parentheses, constants and a fixed list of functions are accepted.
 */
const FUNCS: Record<string, (x: number) => number> = {
  sqrt: Math.sqrt, sin: Math.sin, cos: Math.cos, tan: Math.tan, abs: Math.abs,
  log: Math.log10, ln: Math.log, exp: Math.exp, round: Math.round, floor: Math.floor, ceil: Math.ceil,
};
const CONSTS: Record<string, number> = { pi: Math.PI, e: Math.E };

export function calculate(input: string): number {
  const src = input.toLowerCase().replace(/×/g, "*").replace(/÷/g, "/").replace(/\*\*/g, "^").replace(/,/g, "").replace(/\s+/g, "");
  if (!src) throw new Error("Empty expression");
  if (src.length > 200) throw new Error("Expression too long");
  let i = 0;
  const peek = () => src[i];
  const eat = (c: string) => (src[i] === c ? (i++, true) : false);

  function expr(): number {
    let v = term();
    for (;;) {
      if (eat("+")) v += term();
      else if (eat("-")) v -= term();
      else return v;
    }
  }
  function term(): number {
    let v = power();
    for (;;) {
      if (eat("*")) v *= power();
      else if (eat("/")) {
        const d = power();
        if (d === 0) throw new Error("Division by zero");
        v /= d;
      } else if (eat("%")) v %= power();
      else return v;
    }
  }
  function power(): number {
    const base = unary();
    return eat("^") ? Math.pow(base, power()) : base; // right-associative
  }
  function unary(): number {
    if (eat("-")) return -unary();
    if (eat("+")) return unary();
    return primary();
  }
  function primary(): number {
    if (eat("(")) {
      const v = expr();
      if (!eat(")")) throw new Error("Missing )");
      return v;
    }
    const num = /^\d+(\.\d+)?|^\.\d+/.exec(src.slice(i));
    if (num) {
      i += num[0].length;
      return parseFloat(num[0]);
    }
    const id = /^[a-z]+/.exec(src.slice(i));
    if (id) {
      i += id[0].length;
      if (id[0] in CONSTS) return CONSTS[id[0]];
      const f = FUNCS[id[0]];
      if (f && eat("(")) {
        const v = expr();
        if (!eat(")")) throw new Error("Missing )");
        return f(v);
      }
      throw new Error(`Unknown name "${id[0]}"`);
    }
    throw new Error(`Unexpected "${peek() ?? "end"}"`);
  }

  const v = expr();
  if (i !== src.length) throw new Error(`Unexpected "${src[i]}"`);
  if (!Number.isFinite(v)) throw new Error("Result is not a finite number");
  return Math.round(v * 1e12) / 1e12;
}
