import react from "@vitejs/plugin-react";
import { defineConfig } from "vitest/config";

const backend = "http://localhost:8080";

// The proxy puts the API on the same origin as the page, exactly like nginx does in Docker. So no CORS setup.
export default defineConfig({
  plugins: [react()],
  test: { include: ["src/**/*.test.ts"] },
  server: { port: 5181, strictPort: true, proxy: { "/api": backend } },
});
