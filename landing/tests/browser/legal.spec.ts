import { test, expect } from "./static-site";
import AxeBuilder from "@axe-core/playwright";

test("legal pages are linked, accessible and prepare a deletion request without claiming submission", async ({
  page,
  context,
}) => {
  await context.route(
    /https:\/\/(www\.googletagmanager\.com|connect\.facebook\.net|www\.facebook\.com|.*google-analytics\.com)\//,
    (route) => route.fulfill({ contentType: "text/javascript", body: "" }),
  );
  await page.goto("/");
  await page
    .getByRole("button", { name: "Solo esenciales", exact: true })
    .first()
    .click();
  await page
    .getByRole("link", { name: "Privacidad de la app", exact: true })
    .click();
  await expect(page).toHaveURL(/\/privacidad-app\/$/);
  await expect(page.locator("main")).toContainText("com.fadetechs.conviene");
  await expect(page.locator("main")).toContainText("Documento en preparación.");
  await expect(page.locator('meta[name="robots"]')).toHaveAttribute(
    "content",
    "noindex,nofollow",
  );
  await page
    .getByRole("link", { name: "Eliminar cuenta y datos", exact: false })
    .click();
  await expect(page).toHaveURL(/\/eliminar-cuenta\/$/);
  const request = page.getByRole("link", {
    name: "Preparar correo de eliminación",
    exact: false,
  });
  const href = await request.getAttribute("href");
  expect(href).toMatch(/^mailto:privacidad@conviene\.example\?/);
  const email = new URL(href!);
  expect(email.searchParams.get("subject")).toContain(
    "eliminación de cuenta y datos",
  );
  expect(email.searchParams.get("body")).toContain(
    "no cancela automáticamente",
  );
  await expect(page.locator("main form")).toHaveCount(0);
  await expect(page.locator("main")).toContainText(
    "Debes enviarlo para iniciar la solicitud",
  );
  for (const path of [
    "/privacidad/",
    "/privacidad-app/",
    "/eliminar-cuenta/",
    "/terminos/",
  ]) {
    await page.goto(path);
    for (const width of [390, 1440]) {
      await page.setViewportSize({ width, height: 900 });
      expect(
        await page.evaluate(
          () => document.documentElement.scrollWidth <= innerWidth,
        ),
      ).toBe(true);
    }
    const accessibility = await new AxeBuilder({ page }).analyze();
    expect(
      accessibility.violations.filter((violation) =>
        ["serious", "critical"].includes(violation.impact || ""),
      ),
    ).toEqual([]);
  }
  await page.goto("/eliminar-cuenta/");
  await page.screenshot({
    path: "test-results/eliminar-cuenta-desktop.png",
    fullPage: true,
    animations: "disabled",
  });
  await page.setViewportSize({ width: 390, height: 844 });
  await page.screenshot({
    path: "test-results/eliminar-cuenta-mobile.png",
    fullPage: true,
    animations: "disabled",
  });
});
