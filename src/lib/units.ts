// Unit conversion for the converter tool.

type Kind = "length" | "mass" | "data" | "time" | "temp";
const U: Record<string, { kind: Kind; f: number; label: string }> = {
  mm: { kind: "length", f: 0.001, label: "millimetres" }, cm: { kind: "length", f: 0.01, label: "centimetres" },
  m: { kind: "length", f: 1, label: "metres" }, km: { kind: "length", f: 1000, label: "kilometres" },
  in: { kind: "length", f: 0.0254, label: "inches" }, ft: { kind: "length", f: 0.3048, label: "feet" },
  yd: { kind: "length", f: 0.9144, label: "yards" }, mi: { kind: "length", f: 1609.344, label: "miles" },
  mg: { kind: "mass", f: 1e-6, label: "milligrams" }, g: { kind: "mass", f: 0.001, label: "grams" },
  kg: { kind: "mass", f: 1, label: "kilograms" }, lb: { kind: "mass", f: 0.45359237, label: "pounds" },
  oz: { kind: "mass", f: 0.028349523125, label: "ounces" }, t: { kind: "mass", f: 1000, label: "tonnes" },
  b: { kind: "data", f: 1, label: "bytes" }, kb: { kind: "data", f: 1024, label: "KB" }, mb: { kind: "data", f: 1024 ** 2, label: "MB" },
  gb: { kind: "data", f: 1024 ** 3, label: "GB" }, tb: { kind: "data", f: 1024 ** 4, label: "TB" },
  s: { kind: "time", f: 1, label: "seconds" }, min: { kind: "time", f: 60, label: "minutes" }, h: { kind: "time", f: 3600, label: "hours" },
  d: { kind: "time", f: 86400, label: "days" }, wk: { kind: "time", f: 604800, label: "weeks" },
  c: { kind: "temp", f: 1, label: "°C" }, f: { kind: "temp", f: 1, label: "°F" }, k: { kind: "temp", f: 1, label: "K" },
};

const ALIASES: Record<string, string> = {
  millimeter: "mm", millimeters: "mm", centimeter: "cm", centimeters: "cm", meter: "m", meters: "m", metre: "m", metres: "m",
  kilometer: "km", kilometers: "km", kilometre: "km", kilometres: "km", inch: "in", inches: "in", foot: "ft", feet: "ft",
  yard: "yd", yards: "yd", mile: "mi", miles: "mi", gram: "g", grams: "g", kilogram: "kg", kilograms: "kg", kilo: "kg", kilos: "kg",
  pound: "lb", pounds: "lb", lbs: "lb", ounce: "oz", ounces: "oz", tonne: "t", tonnes: "t", ton: "t",
  byte: "b", bytes: "b", kilobyte: "kb", kilobytes: "kb", megabyte: "mb", megabytes: "mb", gigabyte: "gb", gigabytes: "gb", terabyte: "tb", terabytes: "tb",
  sec: "s", second: "s", seconds: "s", minute: "min", minutes: "min", mins: "min", hour: "h", hours: "h", hr: "h", hrs: "h",
  day: "d", days: "d", week: "wk", weeks: "wk", celsius: "c", "°c": "c", fahrenheit: "f", "°f": "f", kelvin: "k",
};

export const UNIT_KEYS = Object.keys(U);

export function resolveUnit(u: string): string | undefined {
  const k = u.trim().toLowerCase();
  if (k in U) return k;
  return ALIASES[k];
}

export function unitLabel(u: string) { return U[u]?.label ?? u; }

export function convert(value: number, from: string, to: string): number {
  const a = resolveUnit(from), b = resolveUnit(to);
  if (!a) throw new Error(`Unknown unit "${from}"`);
  if (!b) throw new Error(`Unknown unit "${to}"`);
  if (U[a].kind !== U[b].kind) throw new Error(`Can't convert ${U[a].label} to ${U[b].label}`);
  let out: number;
  if (U[a].kind === "temp") {
    const c = a === "c" ? value : a === "f" ? (value - 32) * 5 / 9 : value - 273.15;
    out = b === "c" ? c : b === "f" ? c * 9 / 5 + 32 : c + 273.15;
  } else {
    out = (value * U[a].f) / U[b].f;
  }
  return Math.round(out * 1e6) / 1e6;
}
