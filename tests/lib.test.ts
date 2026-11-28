import { describe, expect, it } from "vitest";
import { calculate } from "@/lib/calc";
import { convert } from "@/lib/units";
import { searchSite } from "@/lib/siteIndex";
import { isSensitive, redact } from "@/lib/privacy";
import { parseLocalIntent, stripWake } from "@/lib/intents";
import { rateLimit } from "@/lib/rateLimit";
import { validateToolCall, TOOL_DECLARATIONS, CONFIRM_TOOLS } from "@/lib/tools";

describe("calculator", () => {
  it("handles precedence and parentheses", () => {
    expect(calculate("2 + 3 * 4")).toBe(14);
    expect(calculate("(2 + 3) * 4")).toBe(20);
    expect(calculate("2^10")).toBe(1024);
    expect(calculate("2^3^2")).toBe(512);
  });
  it("supports words, functions and percent", () => {
    expect(calculate("15% * 200")).toBe(30);
    expect(calculate("sqrt(144) + 1")).toBe(13);
    expect(calculate("12 times 12")).toBe(144);
    expect(calculate("100 divided by 8")).toBe(12.5);
    expect(calculate("-3 + 5")).toBe(2);
    expect(calculate("1,000 * 3")).toBe(3000);
  });
  it("rejects unsafe or invalid input", () => {
    expect(() => calculate("alert(1)")).toThrow();
    expect(() => calculate("1/0")).toThrow(/zero/);
    expect(() => calculate("2 +")).toThrow();
    expect(() => calculate("process.exit()")).toThrow();
  });
});

describe("units", () => {
  it("converts", () => {
    expect(convert(1, "km", "m")).toBe(1000);
    expect(convert(10, "miles", "km")).toBeCloseTo(16.09344, 4);
    expect(convert(100, "c", "f")).toBe(212);
    expect(convert(32, "fahrenheit", "celsius")).toBe(0);
    expect(convert(1, "gb", "mb")).toBe(1024);
    expect(convert(2, "hours", "min")).toBe(120);
  });
  it("rejects incompatible units", () => {
    expect(() => convert(1, "kg", "km")).toThrow(/convert/);
    expect(() => convert(1, "parsec", "km")).toThrow(/Unknown/);
  });
});

describe("site search", () => {
  it("finds pages by keywords", () => {
    expect(searchSite("timer")[0].section).toBe("timer");
    expect(searchSite("voice speed")[0].page).toBe("settings");
    expect(searchSite("screen share")[0].page).toBe("vision");
    expect(searchSite("zzzz")).toHaveLength(0);
  });
});

describe("privacy", () => {
  it("blocks secrets", () => {
    expect(isSensitive("my password is tiger")).toBe(true);
    expect(isSensitive("OTP 123456")).toBe(true);
    expect(isSensitive("4111 1111 1111 1111")).toBe(true);
    expect(isSensitive("मेरा पासवर्ड")).toBe(true);
    expect(isSensitive("I like lofi music")).toBe(false);
    expect(redact("your otp is 482913")).toBe("your otp is [redacted]");
    expect(redact("meet at 6")).toBe("meet at 6");
  });
});

describe("local intents", () => {
  it("detects wake word", () => {
    expect(parseLocalIntent("Hey Jarvis")).toEqual({ kind: "wake" });
    expect(parseLocalIntent("jarvis!")).toEqual({ kind: "wake" });
    expect(parseLocalIntent("हे जार्विस")).toEqual({ kind: "wake" });
    expect(stripWake("Hey Jarvis, what can you do?")).toBe("what can you do?");
    expect(stripWake("what can you do")).toBeNull();
  });
  it("detects stop in all languages", () => {
    for (const s of ["stop", "Ruko", "बस", "jarvis stop", "cancel."]) expect(parseLocalIntent(s)).toEqual({ kind: "stop" });
  });
  it("navigates", () => {
    expect(parseLocalIntent("open settings")).toEqual({ kind: "navigate", page: "settings" });
    expect(parseLocalIntent("go to the memory page")).toEqual({ kind: "navigate", page: "memory" });
    expect(parseLocalIntent("hey jarvis open tools")).toEqual({ kind: "navigate", page: "tools" });
    expect(parseLocalIntent("settings kholo")).toEqual({ kind: "navigate", page: "settings" });
    expect(parseLocalIntent("chat page pe jao")).toEqual({ kind: "navigate", page: "chat" });
  });
  it("leaves rich requests to Gemini", () => {
    expect(parseLocalIntent("what can you do")).toBeNull();
    expect(parseLocalIntent("open settings and change the theme to gold and set voice speed to 1.5")).toBeNull();
    expect(parseLocalIntent("write a poem about stars")).toBeNull();
  });
});

describe("rate limit", () => {
  it("blocks after the limit", () => {
    const now = 1_000_000;
    for (let i = 0; i < 3; i++) expect(rateLimit("t1", 3, 60_000, now + i).ok).toBe(true);
    const r = rateLimit("t1", 3, 60_000, now + 10);
    expect(r.ok).toBe(false);
    expect(r.retryAfter).toBeGreaterThan(0);
    expect(rateLimit("t1", 3, 60_000, now + 61_000).ok).toBe(true);
  });
});

describe("tool validation", () => {
  it("declares tools with valid names", () => {
    expect(TOOL_DECLARATIONS.length).toBeGreaterThanOrEqual(20);
    for (const t of TOOL_DECLARATIONS) expect(t.name as string).toMatch(/^[a-z_]+$/);
    expect(CONFIRM_TOOLS.has("submit_contact_form")).toBe(true);
  });
  it("cleans valid args", () => {
    expect(validateToolCall("navigate", { page: "Settings" })).toEqual({ ok: true, args: { page: "settings" } });
    expect(validateToolCall("start_timer", { seconds: "90" })).toEqual({ ok: true, args: { seconds: 90, label: undefined } });
    expect(validateToolCall("set_voice", { rate: 5 })).toEqual({ ok: true, args: { rate: 2, language: undefined } });
  });
  it("rejects unknown tools and unsafe args", () => {
    expect(validateToolCall("eval_js", { code: "alert(1)" }).ok).toBe(false);
    expect(validateToolCall("open_link", { url: "javascript:alert(1)" }).ok).toBe(false);
    expect(validateToolCall("open_link", { url: "http://insecure.example" }).ok).toBe(false);
    expect(validateToolCall("navigate", { page: "../admin" }).ok).toBe(false);
    expect(validateToolCall("start_timer", { seconds: 0 }).ok).toBe(false);
    expect(validateToolCall("fill_contact_form", { email: "not-an-email" }).ok).toBe(false);
  });
});
