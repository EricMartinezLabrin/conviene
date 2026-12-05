import { defineConfig } from "astro/config";
import { loadEnv } from "vite";
import { readConfig } from "./src/config.mjs";

const config = readConfig({
  ...loadEnv("", process.cwd(), "PUBLIC_"),
  ...process.env,
});
export default defineConfig({
  site: config.siteUrl || undefined,
  output: "static",
  trailingSlash: "always",
  build: { inlineStylesheets: "never" },
});
