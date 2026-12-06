type Price = {
  basePlanId: string;
  regionCode: string;
  currency: string;
  amount: string;
  billingPeriod: string;
  available: boolean;
};
const root = document.querySelector<HTMLElement>("[data-play-catalog]");
const country = document.querySelector<HTMLSelectElement>("#price-country");
if (root && country) {
  let prices: Price[] = [];
  let generation = 0;
  function render() {
    document
      .querySelectorAll<HTMLElement>("[data-play-price]")
      .forEach((element) => {
        const plan = element.dataset.playPrice;
        const price = prices.find(
          (item) =>
            item.basePlanId === plan &&
            item.regionCode === country!.value &&
            item.available,
        );
        if (!price) {
          element.textContent =
            "Consulta disponibilidad y precio en Google Play";
          return;
        }
        const formatted = new Intl.NumberFormat(
          price.regionCode === "CL" ? "es-CL" : "es-MX",
          {
            style: "currency",
            currency: price.currency,
            maximumFractionDigits: price.currency === "CLP" ? 0 : 2,
          },
        ).format(Number(price.amount));
        element.textContent = `${formatted} ${price.currency} / ${plan === "annual" ? "año" : "mes"}`;
      });
  }
  country.addEventListener("change", render);
  async function refresh() {
    const current = ++generation;
    try {
      const response = await fetch(
        new URL("/v1/catalog/prices", root!.dataset.api),
        {
          credentials: "omit",
          redirect: "error",
          cache: "no-store",
          signal: AbortSignal.timeout(8000),
        },
      );
      if (!response.ok) throw new Error("Catalog unavailable");
      const data = await response.json();
      if (current !== generation) return;
      if (
        data.productId !== "conviene_premium" ||
        !Array.isArray(data.prices) ||
        data.prices.length > 4 ||
        !Number.isFinite(data.checkedAt) ||
        Math.abs(Date.now() - data.checkedAt) > 120000
      )
        throw new Error("Invalid catalog");
      prices = data.prices.filter(
        (item: Price) =>
          ["monthly", "annual"].includes(item.basePlanId) &&
          ((item.regionCode === "MX" && item.currency === "MXN") ||
            (item.regionCode === "CL" && item.currency === "CLP")) &&
          item.billingPeriod ===
            (item.basePlanId === "annual" ? "P1Y" : "P1M") &&
          typeof item.amount === "string" &&
          /^\d{1,9}(\.\d{1,9})?$/.test(item.amount) &&
          Number(item.amount) > 0 &&
          item.available === true,
      );
    } catch {
      if (current !== generation) return;
      prices = [];
    }
    render();
  }
  void refresh();
  // Re-read while the tab is visible, including after returning to it.
  setInterval(() => {
    if (!document.hidden) void refresh();
  }, 60000);
  document.addEventListener("visibilitychange", () => {
    if (!document.hidden) void refresh();
  });
}
