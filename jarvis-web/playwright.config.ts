import { defineConfig, devices } from "@playwright/test";

const APP = 3100;
const MOCK = 4011;

export default defineConfig({
  testDir: "tests/e2e",
  timeout: 45_000,
  fullyParallel: false,
  workers: 1,
  reporter: [["list"]],
  use: {
    baseURL: `http://127.0.0.1:${APP}`,
    trace: "off",
    launchOptions: { executablePath: process.env.PW_CHROMIUM || undefined, args: ["--use-gl=swiftshader", "--enable-unsafe-swiftshader", "--ignore-gpu-blocklist"] },
  },
  projects: [
    { name: "desktop-chrome", use: { ...devices["Desktop Chrome"], viewport: { width: 1440, height: 900 } }, testIgnore: /mobile\.spec\.ts/ },
    { name: "android-chrome", use: { ...devices["Pixel 7"] }, testMatch: /mobile\.spec\.ts/ },
  ],
  webServer: [
    { command: `MOCK_GEMINI_PORT=${MOCK} node tests/mock-gemini.mjs`, port: MOCK, reuseExistingServer: false },
    {
      command: `npx next start -p ${APP} -H 127.0.0.1`,
      port: APP,
      reuseExistingServer: false,
      env: { GEMINI_API_KEY: "test-key", GEMINI_BASE_URL: `http://127.0.0.1:${MOCK}/v1beta/`, GEMINI_MODEL: "gemini-2.5-flash", RATE_LIMIT_PER_MINUTE: "1000", NEXT_TELEMETRY_DISABLED: "1" },
    },
  ],
});
