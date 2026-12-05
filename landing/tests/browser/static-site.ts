import { test as base, expect } from "@playwright/test";
import { createServer } from "node:http";
import { readFile, stat } from "node:fs/promises";
import { resolve, sep, extname } from "node:path";

// Serve the actual static build in-process; no npm/watch processes to leave behind on Windows.
export const test = base.extend<{}, { siteUrl: string }>({
  siteUrl: [
    async ({}, use) => {
      const root = resolve(".test-dist");
      const mime: Record<string, string> = {
        ".html": "text/html; charset=utf-8",
        ".js": "text/javascript",
        ".css": "text/css",
        ".webp": "image/webp",
        ".jpg": "image/jpeg",
        ".svg": "image/svg+xml",
        ".woff2": "font/woff2",
        ".xml": "application/xml",
        ".txt": "text/plain",
      };
      const server = createServer(async (request, response) => {
        try {
          let file = resolve(
            root,
            `.${decodeURIComponent(new URL(request.url!, "http://localhost").pathname)}`,
          );
          if (file !== root && !file.startsWith(root + sep))
            throw new Error("invalid path");
          if ((await stat(file)).isDirectory())
            file = resolve(file, "index.html");
          response.setHeader(
            "Content-Type",
            mime[extname(file)] || "application/octet-stream",
          );
          response.end(await readFile(file));
        } catch {
          response.writeHead(404);
          response.end();
        }
      });
      await new Promise<void>((ready) => server.listen(0, "127.0.0.1", ready));
      const address = server.address();
      if (!address || typeof address === "string")
        throw new Error("missing test server port");
      try {
        await use(`http://127.0.0.1:${address.port}`);
      } finally {
        server.closeAllConnections();
        await new Promise<void>((done) => server.close(() => done()));
      }
    },
    { scope: "worker" },
  ],
  baseURL: async ({ siteUrl }, use) => use(siteUrl),
});
export { expect };
