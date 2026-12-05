import type { APIRoute } from "astro";
import { readConfig } from "../config.mjs";
import { legalPublicationErrors } from "../legal-policy.mjs";
export const GET: APIRoute = () => {
  const config = readConfig(import.meta.env);
  const { siteUrl } = config;
  const legalPages = legalPublicationErrors(config).length
    ? []
    : ["/privacidad/", "/privacidad-app/", "/eliminar-cuenta/", "/terminos/"];
  const paths = siteUrl
    ? ["/", ...legalPages]
        .map(
          (path) =>
            `<url><loc>${new URL(path, siteUrl).href.replaceAll("&", "&amp;")}</loc></url>`,
        )
        .join("")
    : "";
  return new Response(
    `<?xml version="1.0" encoding="UTF-8"?><urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">${paths}</urlset>`,
    { headers: { "Content-Type": "application/xml; charset=utf-8" } },
  );
};
