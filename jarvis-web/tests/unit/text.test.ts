import { describe, expect, it } from "vitest";
import { calculate } from "@/lib/calc";
import { parseLocal } from "@/lib/localIntents";
import { searchSite } from "@/lib/siteIndex";
import { SentenceChunker, cleanForSpeech, containsSecret, detectWake, isStopCommand, parseAnswer, resolveLanguage } from "@/lib/text";
import { TOOL_SPECS, toGeminiDeclaration } from "@/lib/tools";

describe("language", () => {
  it("detects Hindi, Hinglish and English", () => {
    expect(resolveLanguage("auto", "मुझे एक कविता सुनाओ")).toBe("hi");
    expect(resolveLanguage("auto", "mujhe ek plan batao")).toBe("hinglish");
    expect(resolveLanguage("auto", "settings kholo")).toBe("hinglish");
    expect(resolveLanguage("auto", "What can you do for me today?")).toBe("en");
    expect(resolveLanguage("hi", "hello")).toBe("hi");
  });
});

describe("wake word and stop", () => {
  it("detects Hey Jarvis with and without a command", () => {
    expect(detectWake("Hey Jarvis")).toBe("");
    expect(detectWake("Hey Jarvis, what can you do?")).toBe("what can you do");
    expect(detectWake("ok jarvis open settings")).toBe("open settings");
    expect(detectWake("हे जार्विस सेटिंग्स खोलो")).toBe("सेटिंग्स खोलो");
    expect(detectWake("I watched a film about jarvisland")).toBeNull();
    expect(detectWake("tell me a joke")).toBeNull();
  });
  it("recognises stop words in three languages", () => {
    for (const s of ["Stop", "stop talking", "bas karo", "रुको", "Jarvis, stop."]) expect(isStopCommand(s)).toBe(true);
    expect(isStopCommand("stop the timer")).toBe(false);
  });
});

describe("confirmations", () => {
  it("understands yes and no", () => {
    for (const y of ["yes", "Yes, do it", "haan", "ठीक है", "okay go ahead", "ji"]) expect(parseAnswer(y)).toBe("yes");
    for (const n of ["no", "don't", "nahi", "नहीं", "cancel that", "mat karo"]) expect(parseAnswer(n)).toBe("no");
    expect(parseAnswer("what's the weather")).toBe("unknown");
  });
});

describe("privacy", () => {
  it("flags secrets, not ordinary facts", () => {
    expect(containsSecret("my password is hunter2")).toBe(true);
    expect(containsSecret("OTP 482913")).toBe(true);
    expect(containsSecret("card 4111 1111 1111 1111")).toBe(true);
    expect(containsSecret("मेरा ओटीपी 1234 है")).toBe(true);
    expect(containsSecret("I prefer TypeScript and dark themes")).toBe(false);
  });
});

describe("speech text", () => {
  it("streams sentence by sentence and strips markdown", () => {
    const c = new SentenceChunker();
    expect(c.push("Hello the")).toEqual([]);
    expect(c.push("re. **How** are")).toEqual(["Hello there."]);
    expect(c.push(" you? Fine")).toEqual(["How are you?"]);
    expect(c.flush()).toBe("Fine");
    expect(new SentenceChunker().push("नमस्ते। आप कैसे हैं? ")).toEqual(["नमस्ते।", "आप कैसे हैं?"]);
    expect(cleanForSpeech("Use `npm i` and see [docs](https://x.y)\n```js\ncode\n```")).toBe("Use npm i and see docs code block");
  });
});

describe("calculator", () => {
  it("evaluates safely", () => {
    expect(calculate("2+3*4")).toBe(14);
    expect(calculate("(12.5*4)^2/2")).toBe(1250);
    expect(calculate("2^3^2")).toBe(512);
    expect(calculate("sqrt(81) + 10 % 4")).toBe(11);
    expect(calculate("-3 + 5")).toBe(2);
    expect(calculate("18 * 2400 / 100")).toBe(432);
    expect(() => calculate("1/0")).toThrow(/zero/);
    expect(() => calculate("alert(1)")).toThrow();
    expect(() => calculate("constructor")).toThrow();
  });
});

describe("local website commands", () => {
  it("navigates and changes theme offline in three languages", () => {
    expect(parseLocal("open settings")).toEqual({ name: "navigate", args: { page: "settings" } });
    expect(parseLocal("go to memory center")).toEqual({ name: "navigate", args: { page: "memory" } });
    expect(parseLocal("settings kholo")).toEqual({ name: "navigate", args: { page: "settings" } });
    expect(parseLocal("सेटिंग्स खोलो")).toEqual({ name: "navigate", args: { page: "settings" } });
    expect(parseLocal("switch to crimson theme")).toEqual({ name: "set_theme", args: { theme: "crimson" } });
    expect(parseLocal("vision")).toEqual({ name: "navigate", args: { page: "vision" } });
  });
  it("leaves real questions for Gemini", () => {
    expect(parseLocal("what can you do")).toBeNull();
    expect(parseLocal("explain how memory works in rust programs in detail please")).toBeNull();
    expect(parseLocal("make the interface look like iron man armour")).toBeNull();
  });
});

describe("site search", () => {
  it("finds relevant articles", () => {
    expect(searchSite("privacy")[0].title).toMatch(/Privacy/);
    expect(searchSite("screen share")[0].page).toBe("vision");
    expect(searchSite("hindi voice")[0].title).toMatch(/Hindi/);
    expect(searchSite("zzzz")).toEqual([]);
  });
});

describe("tool declarations", () => {
  it("are valid Gemini function declarations with no dangerous tools", () => {
    const names = TOOL_SPECS.map((t) => t.name);
    expect(new Set(names).size).toBe(names.length);
    for (const bad of ["eval", "exec", "fetch_url", "shell", "run_code"]) expect(names.some((n) => n.includes(bad))).toBe(false);
    for (const t of TOOL_SPECS) {
      const d = toGeminiDeclaration(t) as { name: string; parameters?: { type: string; properties: object; required?: string[] } };
      expect(d.name).toMatch(/^[a-z_]+$/);
      if (d.parameters) {
        expect(d.parameters.type).toBe("object");
        for (const r of d.parameters.required ?? []) expect(Object.keys(d.parameters.properties)).toContain(r);
      }
    }
    expect(TOOL_SPECS.find((t) => t.name === "fill_form")?.confirm).toBe(true);
  });
});
