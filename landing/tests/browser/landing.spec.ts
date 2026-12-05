import { test, expect } from "./static-site";
import AxeBuilder from "@axe-core/playwright";

test.beforeEach(async ({ context }) => {
  // Synthetic IDs and intercepted SDKs: tests never send events to real accounts.
  await context.route(
    /https:\/\/(www\.googletagmanager\.com|connect\.facebook\.net|www\.facebook\.com|.*google-analytics\.com)\//,
    (route) => route.fulfill({ contentType: "text/javascript", body: "" }),
  );
});

test("no measurement scripts before consent, rejection persists across pages", async ({
  page,
}) => {
  const requests: string[] = [];
  page.on("request", (request) => {
    if (/googletagmanager|fbevents/.test(request.url()))
      requests.push(request.url());
  });
  await page.goto("/");
  await expect(page.locator("#cookie-banner")).toBeVisible();
  await expect(page.locator("#hero-title")).toContainText("Que cada viaje");
  expect(requests).toEqual([]);
  await page
    .getByRole("button", { name: "Solo esenciales", exact: true })
    .first()
    .click();
  await page.goto("/privacidad/");
  await expect(page.locator("#cookie-banner")).toBeHidden();
  expect(requests).toEqual([]);
});

test("independent consent loads only Analytics; withdrawal unloads it", async ({
  page,
}) => {
  await page.goto("/");
  await page.getByRole("button", { name: "Personalizar" }).click();
  await page.getByLabel("Analítica", { exact: false }).check();
  await page.getByRole("button", { name: "Guardar selección" }).click();
  await expect(page.locator('script[src*="googletagmanager"]')).toHaveCount(1);
  await expect(page.locator('script[src*="fbevents"]')).toHaveCount(0);
  await page
    .getByRole("button", { name: "Configurar cookies", exact: true })
    .click();
  await expect(page.locator("#cookie-dialog")).toBeVisible();
  await page
    .locator("#cookie-dialog")
    .getByRole("button", { name: "Solo esenciales" })
    .click();
  await expect(page.locator('script[src*="googletagmanager"]')).toHaveCount(0);
  await expect
    .poll(() =>
      page.evaluate(
        () =>
          JSON.parse(localStorage.getItem("conviene:consent:v1")!).analytics,
      ),
    )
    .toBe(false);
});

test("subscription clicks measure intent and never report a paid purchase", async ({
  page,
}) => {
  await page.goto("/");
  await page.getByRole("button", { name: "Aceptar todas" }).first().click();
  await expect(page.locator('script[src*="fbevents"]')).toHaveCount(1);
  // Keep the real CTA on page for inspection, without navigating to the store.
  await page.evaluate(() =>
    document.addEventListener("click", (event) => event.preventDefault()),
  );
  await page.locator('[data-track="subscribe_click"]').first().click();
  const events = await page.evaluate(() => ({
    ga: (window.dataLayer || []).map((event) =>
      Array.from(event as ArrayLike<unknown>),
    ),
    meta: window.fbq?.queue,
  }));
  expect(JSON.stringify(events)).toContain("subscribe_click");
  expect(JSON.stringify(events)).not.toMatch(
    /Purchase|purchase|InitiateCheckout/,
  );
  await page.reload();
  await expect(page.locator('script[src*="googletagmanager"]')).toHaveCount(1);
  await expect(page.locator('script[src*="fbevents"]')).toHaveCount(1);
});

test("screens, FAQ, keyboard controls and layouts work at mobile and desktop widths", async ({
  page,
}) => {
  const errors: string[] = [];
  page.on("pageerror", (error) => errors.push(error.message));
  await page.goto("/");
  await page
    .getByRole("button", { name: "Solo esenciales", exact: true })
    .first()
    .click();
  await page.getByRole("button", { name: /Finanzas de tu jornada/ }).focus();
  await page.keyboard.press("Enter");
  await expect(page.locator("#screen-finanzas")).toBeVisible();
  await expect(page.locator("#screen-radar")).toBeHidden();
  await page
    .locator("summary")
    .filter({ hasText: "¿Conviene acepta viajes por mí?" })
    .click();
  await expect(
    page.getByText("No. Conviene te ayuda", { exact: false }),
  ).toBeVisible();
  for (const width of [360, 390, 768, 1440]) {
    await page.setViewportSize({ width, height: 900 });
    await expect
      .poll(() =>
        page.evaluate(() => document.documentElement.scrollWidth <= innerWidth),
      )
      .toBe(true);
  }
  await page.evaluate(() => document.fonts.ready);
  await page.evaluate(() => {
    (document.activeElement as HTMLElement)?.blur();
    window.scrollTo({ top: 0, behavior: "instant" });
  });
  await page.screenshot({
    path: "test-results/landing-desktop.png",
    fullPage: true,
    animations: "disabled",
  });
  await page.setViewportSize({ width: 390, height: 844 });
  await page.screenshot({
    path: "test-results/landing-mobile.png",
    fullPage: true,
    animations: "disabled",
  });
  expect(errors).toEqual([]);
});

test("main page and cookie dialog have no serious accessibility violations", async ({
  page,
}) => {
  await page.goto("/");
  const main = await new AxeBuilder({ page }).analyze();
  expect(
    main.violations.filter((violation) =>
      ["serious", "critical"].includes(violation.impact || ""),
    ),
  ).toEqual([]);
  await page.getByRole("button", { name: "Personalizar" }).click();
  const dialog = await new AxeBuilder({ page })
    .include("#cookie-dialog")
    .analyze();
  expect(
    dialog.violations.filter((violation) =>
      ["serious", "critical"].includes(violation.impact || ""),
    ),
  ).toEqual([]);
});

test("blocked storage still allows consent and navigation", async ({
  page,
}) => {
  await page.addInitScript(() => {
    Storage.prototype.getItem = () => {
      throw new Error("storage blocked");
    };
    Storage.prototype.setItem = () => {
      throw new Error("storage blocked");
    };
  });
  await page.goto("/");
  await page
    .getByRole("button", { name: "Solo esenciales", exact: true })
    .first()
    .click();
  await expect(page.locator("#cookie-banner")).toBeHidden();
  await page.getByRole("button", { name: /Mínimos a tu medida/ }).click();
  await expect(page.locator("#screen-reglas")).toBeVisible();
});
