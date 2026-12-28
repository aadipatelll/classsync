import { defineConfig, devices } from "@playwright/test";

/** Runs against the full Docker Compose stack, so nginx, the API, PostgreSQL and Redis are all real. */
export default defineConfig({
  testDir: "./tests",
  fullyParallel: true,
  forbidOnly: !!process.env.CI,
  reporter: process.env.CI ? [["list"], ["html", { open: "never" }]] : "list",
  // Generous, because antivirus on Windows can pause local HTTP traffic for about ten seconds.
  timeout: 60_000,
  expect: { timeout: 20_000 },
  use: {
    baseURL: process.env.BASE_URL ?? "http://localhost:5180",
    trace: "retain-on-failure",
  },
  projects: [{ name: "chromium", use: { ...devices["Desktop Chrome"] } }],
});
