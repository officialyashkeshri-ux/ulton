import { expect, lastJarvis, test } from "./fixtures";

test("Android Chrome: layout, bottom navigation and a conversation", async ({ jarvisPage: page }) => {
  const width = await page.evaluate(() => document.documentElement.scrollWidth);
  expect(width).toBeLessThanOrEqual(page.viewportSize()!.width); // no horizontal scroll
  await expect(page.getByTestId("core")).toBeVisible();
  await page.getByTestId("chat-input").fill("What can you do?");
  await page.getByRole("button", { name: "Send message" }).click();
  await expect(lastJarvis(page)).toContainText("much more");
  await page.locator('nav[aria-label="Main"]').last().getByRole("link", { name: "Tools" }).click();
  await expect(page).toHaveURL(/\/tools$/);
});

test("Android Chrome: mic button drives single-shot recognition", async ({ jarvisPage: page }) => {
  await page.getByTestId("mic-button").click();
  await expect.poll(() => page.evaluate(() => (window as any).__sr.starts)).toBeGreaterThan(0);
  await page.evaluate(() => (window as any).__sr.say("open memory"));
  await expect(page).toHaveURL(/\/memory$/);
});
