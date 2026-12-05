import { spawnSync } from "node:child_process";

// Separate output and synthetic IDs keep testing artifacts out of the shipping build.
const build = spawnSync(
  process.execPath,
  ["node_modules/astro/bin/astro.mjs", "build", "--outDir", ".test-dist"],
  {
    stdio: "inherit",
    env: {
      ...process.env,
      ASTRO_TELEMETRY_DISABLED: "1",
      PUBLIC_GA_MEASUREMENT_ID: "G-TEST123",
      PUBLIC_META_PIXEL_ID: "123456789012345",
      PUBLIC_PLAY_STORE_URL:
        "https://play.google.com/store/apps/details?id=com.fadetechs.conviene",
      PUBLIC_SUPPORT_EMAIL: "privacidad@conviene.example",
      PUBLIC_LEGAL_OWNER: "Responsable de pruebas",
      PUBLIC_LEGAL_COUNTRY: "México",
    },
  },
);
if (build.status !== 0) process.exit(build.status || 1);
const tests = spawnSync(
  process.execPath,
  ["node_modules/@playwright/test/cli.js", "test"],
  { stdio: "inherit", env: process.env },
);
process.exitCode = tests.status || (tests.error ? 1 : 0);
