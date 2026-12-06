import { test, expect } from "./static-site";

test("reads Play base prices by country, refreshes and removes stale amounts on failure", async ({
  page,
}) => {
  let amount = "99.5";
  let available = true;
  await page.route(
    "https://conviene-server.fadetechs.com/v1/catalog/prices",
    (route) =>
      available
        ? route.fulfill({
            json: {
              productId: "conviene_premium",
              checkedAt: Date.now(),
              prices: [
                {
                  basePlanId: "monthly",
                  regionCode: "MX",
                  currency: "MXN",
                  amount,
                  billingPeriod: "P1M",
                  available: true,
                },
                {
                  basePlanId: "annual",
                  regionCode: "MX",
                  currency: "MXN",
                  amount: "999",
                  billingPeriod: "P1Y",
                  available: true,
                },
                {
                  basePlanId: "monthly",
                  regionCode: "CL",
                  currency: "CLP",
                  amount: "5000",
                  billingPeriod: "P1M",
                  available: true,
                },
                {
                  basePlanId: "annual",
                  regionCode: "CL",
                  currency: "CLP",
                  amount: "50000",
                  billingPeriod: "P1Y",
                  available: false,
                },
              ],
            },
          })
        : route.fulfill({
            status: 503,
            json: { error: "PLAY_CATALOG_DISABLED" },
          }),
  );
  await page.goto("/");
  const monthly = page.locator('[data-play-price="monthly"]');
  const annual = page.locator('[data-play-price="annual"]');
  await expect(monthly).toContainText("99.50 MXN / mes");
  await expect(annual).toContainText("999.00 MXN / año");
  await page.getByLabel("Precios base para").selectOption("CL");
  await expect(monthly).toContainText("CLP / mes");
  await expect(annual).toContainText("Consulta disponibilidad");
  await page.getByLabel("Precios base para").selectOption("MX");
  amount = "149";
  await page.evaluate(() =>
    document.dispatchEvent(new Event("visibilitychange")),
  );
  await expect(monthly).toContainText("149.00 MXN / mes");
  available = false;
  await page.evaluate(() =>
    document.dispatchEvent(new Event("visibilitychange")),
  );
  await expect(monthly).toHaveText(
    "Consulta disponibilidad y precio en Google Play",
  );
  await expect(annual).toHaveText(
    "Consulta disponibilidad y precio en Google Play",
  );
});

test("never renders an old or mismatched Google Play catalog", async ({
  page,
}) => {
  await page.route(
    "https://conviene-server.fadetechs.com/v1/catalog/prices",
    (route) =>
      route.fulfill({
        json: {
          productId: "other",
          checkedAt: Date.now() - 600000,
          prices: [
            {
              basePlanId: "monthly",
              regionCode: "MX",
              currency: "MXN",
              amount: "1",
              billingPeriod: "P1M",
              available: true,
            },
          ],
        },
      }),
  );
  await page.goto("/");
  await expect(page.locator('[data-play-price="monthly"]')).toHaveText(
    "Consulta disponibilidad y precio en Google Play",
  );
});
