import type { APIRoute } from "astro";
import { readConfig } from "../config.mjs";
export const GET: APIRoute = () => {
  const { siteUrl } = readConfig(import.meta.env);
  return new Response(
    siteUrl
      ? `User-agent: *\nAllow: /\nSitemap: ${new URL("/sitemap.xml", siteUrl).href}\n`
      : "User-agent: *\nDisallow: /\n",
    { headers: { "Content-Type": "text/plain; charset=utf-8" } },
  );
};
