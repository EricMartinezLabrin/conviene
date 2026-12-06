import { legalPublicationErrors } from "./legal-policy.mjs";
/** Shared build-time configuration; invalid destinations must never become CTAs. */
export function readConfig(env) {
  const value = (key) => String(env[key] ?? "").trim();
  const https = (key) => {
    const input = value(key);
    if (!input) return "";
    let url;
    try {
      url = new URL(input);
    } catch {
      throw new Error(`${key}: URL inválida`);
    }
    if (
      url.protocol !== "https:" ||
      url.username ||
      url.password ||
      url.hostname === "localhost" ||
      url.hostname.endsWith(".localhost") ||
      /^[\d.]+$/.test(url.hostname) ||
      url.hostname.includes(":")
    ) {
      throw new Error(`${key}: usa una URL HTTPS pública sin credenciales`);
    }
    if (
      key === "PUBLIC_SITE_URL" &&
      (url.pathname !== "/" || url.search || url.hash)
    ) {
      throw new Error(
        `${key}: configura solo el origen, sin ruta ni parámetros`,
      );
    }
    return url.href;
  };
  const playUrl = https("PUBLIC_PLAY_STORE_URL");
  if (playUrl) {
    const url = new URL(playUrl);
    if (
      url.hostname !== "play.google.com" ||
      url.pathname !== "/store/apps/details" ||
      url.searchParams.get("id") !== "com.fadetechs.conviene"
    ) {
      throw new Error(
        "PUBLIC_PLAY_STORE_URL: debe ser la ficha de com.fadetechs.conviene",
      );
    }
  }
  const gaId = value("PUBLIC_GA_MEASUREMENT_ID");
  const pixelId = value("PUBLIC_META_PIXEL_ID");
  const supportEmail = value("PUBLIC_SUPPORT_EMAIL");
  if (gaId && !/^G-[A-Z0-9]+$/.test(gaId))
    throw new Error("PUBLIC_GA_MEASUREMENT_ID inválido");
  if (pixelId && !/^\d{5,25}$/.test(pixelId))
    throw new Error("PUBLIC_META_PIXEL_ID inválido");
  if (
    supportEmail &&
    !/^[^\s@<>?]+@[^\s@<>?]+\.[^\s@<>?]+$/.test(supportEmail)
  ) {
    throw new Error("PUBLIC_SUPPORT_EMAIL inválido");
  }
  const siteUrl = https("PUBLIC_SITE_URL");
  const localPage = (path) => (siteUrl ? new URL(path, siteUrl).href : path);
  return {
    siteUrl,
    apiBaseUrl: https("PUBLIC_API_BASE_URL") || "https://conviene-server.fadetechs.com/",
    playUrl,
    apkUrl: https("PUBLIC_APK_URL"),
    appPrivacyUrl:
      https("PUBLIC_APP_PRIVACY_URL") || localPage("/privacidad-app/"),
    deletionUrl:
      https("PUBLIC_ACCOUNT_DELETION_URL") || localPage("/eliminar-cuenta/"),
    supportEmail,
    legalOwner: value("PUBLIC_LEGAL_OWNER"),
    legalCountry: value("PUBLIC_LEGAL_COUNTRY"),
    gaId,
    pixelId,
  };
}

export function launchErrors(config) {
  return [
    !config.siteUrl && "PUBLIC_SITE_URL",
    !config.playUrl && "PUBLIC_PLAY_STORE_URL (suscripciones en Google Play)",
    ...legalPublicationErrors(config),
  ].filter(Boolean);
}
