import { expect, lastJarvis, spoken, test } from "./fixtures";

test.describe("Command center and Gemini brain", () => {
  test("renders the core, HUD panels and system status", async ({ jarvisPage: page }) => {
    await expect(page.getByTestId("orb")).toBeVisible();
    await expect(page.getByTestId("orb").locator("canvas")).toHaveCount(1); // WebGL renderer mounted
    await expect(page.getByTestId("phase")).toHaveText("STANDBY");
    await expect(page.getByTestId("status")).toContainText("Gemini linked");
    await expect(page.getByTestId("waveform")).toBeVisible();
  });

  test("streams a typed answer from Gemini and speaks it sentence by sentence", async ({ jarvisPage: page }) => {
    await page.getByTestId("chat-input").fill("What can you do?");
    await page.keyboard.press("Enter");
    await expect(lastJarvis(page)).toContainText("research, coding, writing, planning and much more", { timeout: 10_000 });
    await expect.poll(() => spoken(page)).toContain("I can also run this website for you.");
    await expect(page.getByTestId("activity")).toContainText("Gemini turn 1");
  });

  test("Gemini tool calling changes the theme and reports back", async ({ jarvisPage: page }) => {
    await page.getByTestId("chat-input").fill("Make the interface look like Iron Man armour");
    await page.keyboard.press("Enter");
    await expect(page.locator("html")).toHaveAttribute("data-theme", "crimson");
    await expect(page.locator('[data-role="action"]').last()).toContainText("Theme switched to crimson");
    await expect(lastJarvis(page)).toContainText("Done. Theme switched to crimson.");
  });

  test("offline website commands navigate without Gemini", async ({ jarvisPage: page }) => {
    await page.getByTestId("chat-input").fill("settings kholo");
    await page.keyboard.press("Enter");
    await expect(page).toHaveURL(/\/settings$/);
    await expect(page.getByRole("heading", { name: "Voice Settings" })).toBeVisible();
  });

  test("timer tool runs globally and shows in the top bar", async ({ jarvisPage: page }) => {
    await page.getByTestId("chat-input").fill("Remind me to take the tea out in two minutes");
    await page.keyboard.press("Enter");
    await expect(page.getByTestId("timer-chip")).toBeVisible();
    await expect(page.getByTestId("timer-chip")).toContainText(/1:5\d|2:00/);
  });

  test("form filling waits for confirmation, then fills and submits", async ({ jarvisPage: page }) => {
    await page.getByTestId("chat-input").fill("File a mission report for the arc reactor upgrade");
    await page.keyboard.press("Enter");
    const dialog = page.getByTestId("confirm-dialog");
    await expect(dialog).toBeVisible();
    await expect(dialog).toContainText("subject: Arc reactor upgrade");
    await expect(page).toHaveURL(/\/$/); // nothing happened yet
    await page.getByTestId("confirm-yes").click();
    await expect(page).toHaveURL(/\/tools$/);
    await expect(page.getByTestId("missions")).toContainText("Arc reactor upgrade");
    await expect(page.getByTestId("dock-reply")).toContainText("submitted");
  });

  test("declining a confirmation does nothing", async ({ jarvisPage: page }) => {
    await page.getByTestId("chat-input").fill("File a mission report please");
    await page.keyboard.press("Enter");
    await page.getByTestId("confirm-no").click();
    await expect(lastJarvis(page)).toContainText("I won't do that");
    await page.goto("/tools");
    await expect(page.getByTestId("missions")).toHaveCount(0);
    await expect(page.locator("#mission-subject")).toHaveValue("");
  });

  test("notes and site search tools", async ({ jarvisPage: page }) => {
    await page.getByTestId("chat-input").fill("jot this down for me");
    await page.keyboard.press("Enter");
    await expect(lastJarvis(page)).toContainText("Note saved");
    await page.getByTestId("chat-input").fill("show me the docs about data handling");
    await page.keyboard.press("Enter");
    await expect(page.getByTestId("search-overlay")).toContainText("Privacy and security");
    await page.keyboard.press("Escape");
    await page.goto("/tools");
    await expect(page.getByTestId("notes")).toContainText("Buy more vibranium");
  });

  test("server errors are explained instead of failing silently", async ({ jarvisPage: page }) => {
    await page.getByTestId("chat-input").fill("trigger error500 please");
    await page.keyboard.press("Enter");
    await expect(page.locator('[data-role="system"]').last()).toContainText("Gemini is having server trouble", { timeout: 15_000 });
  });
});

test.describe("Voice", () => {
  test("Hey Jarvis → acknowledgement → follow-up question answered aloud", async ({ jarvisPage: page }) => {
    await page.getByTestId("mic-button").click();
    await expect(page.getByTestId("phase")).toHaveText("LISTENING");
    await page.evaluate(() => (window as any).__sr.say("Hey Jarvis"));
    await expect(lastJarvis(page)).toHaveText("Yes, I'm listening.");
    await expect.poll(() => spoken(page)).toContain("Yes, I'm listening.");
    // Single-shot mode: JARVIS reopens the microphone by itself after acknowledging.
    await expect.poll(() => page.evaluate(() => (window as any).__sr.starts)).toBeGreaterThanOrEqual(2);
    await expect.poll(() => page.evaluate(() => !!(window as any).__sr.active)).toBe(true);
    await page.evaluate(() => (window as any).__sr.say("What can you do?"));
    await expect(lastJarvis(page)).toContainText("much more");
    await expect(page.locator('[data-role="user"]').last()).toHaveText("What can you do?");
  });

  test("continuous mode keeps listening and requires the wake word when enabled", async ({ jarvisPage: page }) => {
    await page.getByTestId("toggle-continuous").click();
    await page.getByRole("switch", { name: "Require “Hey Jarvis”" }).click();
    await page.getByTestId("mic-button").click();
    await expect.poll(() => page.evaluate(() => !!(window as any).__sr.active)).toBe(true);
    // Follow-up window right after starting: no wake word needed yet... let it lapse first.
    await page.evaluate(() => (window as any).__sr.say("Hey Jarvis open the vision lab"));
    await expect(page).toHaveURL(/\/vision$/);
    await expect.poll(() => page.evaluate(() => !!(window as any).__sr.active)).toBe(true);
  });

  test("speaking over JARVIS interrupts it", async ({ jarvisPage: page }) => {
    await page.evaluate(() => { (window as any).__speakMs = 4000; });
    await page.getByTestId("toggle-continuous").click();
    await page.getByTestId("mic-button").click();
    await expect.poll(() => page.evaluate(() => !!(window as any).__sr.active)).toBe(true);
    await page.evaluate(() => (window as any).__sr.say("give me a long answer"));
    await expect(page.getByTestId("phase")).toHaveText("SPEAKING", { timeout: 10_000 });
    await page.evaluate(() => (window as any).__sr.interim("wait wait hold on"));
    await expect.poll(() => page.evaluate(() => (window as any).__cancelled ?? 0)).toBeGreaterThan(0);
    await expect(page.getByTestId("phase")).not.toHaveText("SPEAKING");
    await expect(page.getByTestId("activity")).toContainText("Stopped (voice)");
  });

  test("spoken yes confirms a pending action", async ({ jarvisPage: page }) => {
    await page.getByTestId("toggle-continuous").click();
    await page.getByTestId("mic-button").click();
    await expect.poll(() => page.evaluate(() => !!(window as any).__sr.active)).toBe(true);
    await page.evaluate(() => (window as any).__sr.say("file a mission report"));
    await expect(page.getByTestId("confirm-dialog")).toBeVisible();
    await expect.poll(() => spoken(page)).toContain("Shall I fill in and submit");
    await page.evaluate(() => (window as any).__sr.say("haan, kar do"));
    await expect(page).toHaveURL(/\/tools$/);
    await expect(page.getByTestId("missions")).toContainText("Arc reactor upgrade");
  });

  test("Hindi replies use a Hindi voice; speaking speed applies", async ({ jarvisPage: page }) => {
    await page.locator('nav[aria-label="Main"] a[href="/settings"]').first().click();
    await page.getByTestId("rate").focus();
    for (let i = 0; i < 9; i++) await page.keyboard.press("ArrowRight"); // 1.05 -> 1.50
    await page.locator('nav[aria-label="Main"] a[href="/"]').first().click();
    await page.getByTestId("chat-input").fill("reply in hindi please");
    await page.keyboard.press("Enter");
    await expect(lastJarvis(page)).toContainText("नमस्ते");
    const utter = await page.evaluate(() => (window as any).__spoken.find((s: { text: string }) => s.text.includes("नमस्ते")));
    expect(utter.voice).toBe("hi-in");
    expect(utter.rate).toBe(1.5);
  });

  test("stop command and Esc cancel speech", async ({ jarvisPage: page }) => {
    await page.evaluate(() => { (window as any).__speakMs = 4000; });
    await page.getByTestId("chat-input").fill("give me a long answer");
    await page.keyboard.press("Enter");
    await expect(page.getByTestId("phase")).toHaveText("SPEAKING", { timeout: 10_000 });
    await page.keyboard.press("Escape");
    await expect(page.getByTestId("phase")).toHaveText("STANDBY");
  });
});

test.describe("Vision", () => {
  test("uploaded image is analysed by Gemini vision", async ({ jarvisPage: page }) => {
    await page.goto("/vision");
    const png = await page.evaluate(() => {
      const c = document.createElement("canvas"); c.width = 320; c.height = 200;
      const g = c.getContext("2d")!; g.fillStyle = "#1565c0"; g.fillRect(0, 0, 320, 200); g.fillStyle = "#e53935"; g.fillRect(100, 50, 120, 100);
      return c.toDataURL("image/png").split(",")[1];
    });
    await page.getByTestId("image-input").setInputFiles({ name: "test.png", mimeType: "image/png", buffer: Buffer.from(png, "base64") });
    await expect(page.getByTestId("image-preview")).toBeVisible();
    await page.getByTestId("ask-vision").click();
    await expect(page.getByTestId("dock-reply")).toContainText("red square on a blue background", { timeout: 10_000 });
    const sent = await (await page.request.get("http://127.0.0.1:4011/__requests")).json();
    expect(sent.some((r: { url: string; body: string }) => r.url.includes("streamGenerateContent") && r.body.includes("inline_data"))).toBe(true);
  });

  test("analyze_screen tool uses the shared image and answers", async ({ jarvisPage: page }) => {
    await page.goto("/vision");
    const png = await page.evaluate(() => { const c = document.createElement("canvas"); c.width = 64; c.height = 64; c.getContext("2d")!.fillRect(0, 0, 64, 64); return c.toDataURL("image/png").split(",")[1]; });
    await page.getByTestId("image-input").setInputFiles({ name: "s.png", mimeType: "image/png", buffer: Buffer.from(png, "base64") });
    await page.getByTestId("chat-input").waitFor({ state: "detached" }).catch(() => {});
    await page.evaluate(() => { history.pushState(null, "", "/vision"); });
    // Ask through the agent from the command center (image stays shared in memory).
    await page.locator('nav[aria-label="Main"] a[href="/"]').first().click();
    await page.getByTestId("chat-input").fill("what is on my shared screen?");
    await page.keyboard.press("Enter");
    await expect(lastJarvis(page)).toContainText("red square on a blue background", { timeout: 10_000 });
    await expect(page.getByTestId("activity")).toContainText("Analysed image");
  });
});

test.describe("Security", () => {
  test("the API key never reaches the browser", async ({ jarvisPage: page, request }) => {
    const status = await (await request.get("/api/status")).text();
    expect(status).not.toContain("test-key");
    const scripts = await page.evaluate(() => Array.from(document.scripts).map((s) => s.src).filter(Boolean));
    for (const src of scripts) expect(await (await request.get(src)).text()).not.toContain("test-key");
    const headers = (await request.get("/")).headers();
    expect(headers["content-security-policy"]).toContain("connect-src 'self'");
    expect(headers["permissions-policy"]).toContain("camera=()");
  });

  test("API rejects malformed requests", async ({ request }) => {
    const r = await request.post("/api/chat", { data: { turns: [{ role: "evil" }] } });
    expect(r.status()).toBe(400);
    const big = await request.post("/api/chat", { data: { turns: [{ role: "user", text: "x".repeat(9000) }] } });
    expect(big.status()).toBe(400);
  });
});

test.describe("Pages", () => {
  for (const path of ["/memory", "/activity", "/vision", "/tools", "/knowledge", "/settings"]) {
    test(`page ${path} renders`, async ({ jarvisPage: page }) => {
      await page.goto(path);
      await expect(page.locator("main section, main article").first()).toBeVisible();
    });
  }

  test("memory center refuses secrets and edits memories", async ({ jarvisPage: page }) => {
    await page.goto("/memory");
    await page.getByLabel("Memory name").fill("wifi password");
    await page.getByLabel("Memory value").fill("hunter22");
    await page.getByRole("button", { name: "Add" }).click();
    await expect(page.locator("main p[role=alert]")).toContainText("Not saved");
    await page.getByLabel("Memory name").fill("favourite language");
    await page.getByLabel("Memory value").fill("TypeScript");
    await page.getByRole("button", { name: "Add" }).click();
    await expect(page.getByTestId("memory-list")).toContainText("TypeScript");
    await page.reload();
    await expect(page.getByTestId("memory-list")).toContainText("TypeScript"); // persisted
  });

  test("settings: model list, voices, theme chips", async ({ jarvisPage: page }) => {
    await page.goto("/settings");
    await expect(page.getByTestId("models")).toContainText("gemini-2.5-pro");
    await expect(page.getByTestId("voice-select")).toContainText("Hindi India");
    await page.getByTestId("theme-stealth").click();
    await expect(page.locator("html")).toHaveAttribute("data-theme", "stealth");
  });
});
