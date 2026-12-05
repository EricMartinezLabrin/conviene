export {};
type Consent = {
  version: 1;
  analytics: boolean;
  marketing: boolean;
  savedAt: number;
};
type QueueFunction = ((...args: unknown[]) => void) & {
  queue?: unknown[][];
  callMethod?: (...args: unknown[]) => void;
  loaded?: boolean;
  version?: string;
  push?: QueueFunction;
};
declare global {
  interface Window {
    dataLayer?: unknown[];
    gtag?: (...args: unknown[]) => void;
    fbq?: QueueFunction;
    _fbq?: QueueFunction;
  }
}

const key = "conviene:consent:v1";
const maxAge = 180 * 24 * 60 * 60 * 1000;
const empty = (): Consent => ({
  version: 1,
  analytics: false,
  marketing: false,
  savedAt: Date.now(),
});
function readConsent(): Consent | null {
  try {
    const stored = JSON.parse(localStorage.getItem(key) || "null");
    if (
      stored?.version !== 1 ||
      typeof stored.analytics !== "boolean" ||
      typeof stored.marketing !== "boolean" ||
      !Number.isFinite(stored.savedAt) ||
      stored.savedAt > Date.now() ||
      Date.now() - stored.savedAt > maxAge
    )
      return null;
    return stored;
  } catch {
    return null;
  }
}
const config = document.querySelector<HTMLElement>("#measurement-config")!;
const gaId = config.dataset.ga || "";
const pixelId = config.dataset.pixel || "";
const banner = document.querySelector<HTMLElement>("#cookie-banner")!;
const dialog = document.querySelector<HTMLDialogElement>("#cookie-dialog")!;
const analyticsInput =
  document.querySelector<HTMLInputElement>("#consent-analytics")!;
const marketingInput =
  document.querySelector<HTMLInputElement>("#consent-marketing")!;
let consent = readConsent();
let gaLoaded = false;
let metaLoaded = false;

function loadScript(src: string) {
  const script = document.createElement("script");
  script.async = true;
  script.src = src;
  document.head.append(script);
}
function applyConsent() {
  if (consent?.analytics && gaId && !gaLoaded) {
    gaLoaded = true;
    window.dataLayer = window.dataLayer || [];
    window.gtag = function () {
      window.dataLayer!.push(arguments);
    };
    window.gtag("consent", "default", {
      analytics_storage: "granted",
      ad_storage: "denied",
      ad_user_data: "denied",
      ad_personalization: "denied",
    });
    window.gtag("js", new Date());
    window.gtag("config", gaId, {
      send_page_view: false,
      allow_google_signals: false,
      allow_ad_personalization_signals: false,
      page_location: `${location.origin}${location.pathname}`,
      page_referrer: "",
    });
    window.gtag("event", "page_view", {
      page_location: `${location.origin}${location.pathname}`,
      page_title: document.title,
    });
    loadScript(`https://www.googletagmanager.com/gtag/js?id=${gaId}`);
  }
  if (consent?.marketing && pixelId && !metaLoaded) {
    metaLoaded = true;
    const fbq: QueueFunction = (...args) => {
      if (fbq.callMethod) fbq.callMethod(...args);
      else fbq.queue!.push(args);
    };
    fbq.queue = [];
    fbq.loaded = true;
    fbq.version = "2.0";
    fbq.push = fbq;
    window.fbq = fbq;
    window._fbq = fbq;
    fbq("consent", "grant");
    fbq("init", pixelId);
    fbq("track", "PageView");
    loadScript("https://connect.facebook.net/en_US/fbevents.js");
  }
}
function clearMeasurementCookies() {
  for (const cookie of document.cookie.split(";")) {
    const name = cookie.split("=")[0].trim();
    if (!/^(_ga(?:_|$)|_gid$|_gat|_fbp$|_fbc$)/.test(name)) continue;
    const expired = `${name}=; Max-Age=0; path=/; SameSite=Lax`;
    document.cookie = expired;
    const parts = location.hostname.split(".");
    for (let index = 0; index < parts.length - 1; index++) {
      document.cookie = `${expired}; domain=.${parts.slice(index).join(".")}`;
    }
  }
}
function saveConsent(next: Consent) {
  const revoked =
    (!!consent?.analytics && !next.analytics) ||
    (!!consent?.marketing && !next.marketing);
  if (gaLoaded && !next.analytics)
    window.gtag?.("consent", "update", { analytics_storage: "denied" });
  if (metaLoaded && !next.marketing) window.fbq?.("consent", "revoke");
  consent = next;
  try {
    localStorage.setItem(key, JSON.stringify(next));
  } catch {
    /* In-memory choice still works for this visit. */
  }
  banner.hidden = true;
  dialog.close();
  if (revoked) {
    clearMeasurementCookies();
    // Unload third-party runtimes as well as withdrawing their storage permissions.
    location.reload();
    return;
  }
  applyConsent();
}
document
  .querySelectorAll<HTMLElement>("[data-cookie-settings]")
  .forEach((button) => {
    button.addEventListener("click", () => {
      analyticsInput.checked = consent?.analytics ?? false;
      marketingInput.checked = consent?.marketing ?? false;
      dialog.showModal();
    });
  });
document
  .querySelector("#close-cookie-dialog")!
  .addEventListener("click", () => dialog.close());
document.querySelectorAll<HTMLElement>("[data-consent]").forEach((button) => {
  button.addEventListener("click", () => {
    const action = button.dataset.consent;
    saveConsent({
      ...empty(),
      analytics:
        action === "accept" || (action === "save" && analyticsInput.checked),
      marketing:
        action === "accept" || (action === "save" && marketingInput.checked),
    });
  });
});
// Measure intent only. A click cannot prove an installation or a paid subscription.
document.addEventListener("click", (event) => {
  const target =
    event.target instanceof Element
      ? event.target.closest<HTMLElement>("[data-track]")
      : null;
  if (!target || (target instanceof HTMLButtonElement && target.disabled))
    return;
  const name = target.dataset.track;
  if (
    !name ||
    !["download_click", "subscribe_click", "support_click"].includes(name)
  )
    return;
  const params = {
    placement: target.dataset.placement || "page",
    destination: target.dataset.destination || "play",
  };
  if (consent?.analytics)
    window.gtag?.("event", name, { ...params, transport_type: "beacon" });
  if (consent?.marketing) window.fbq?.("trackCustom", name, params);
});
banner.hidden = !!consent || (!gaId && !pixelId);
applyConsent();
