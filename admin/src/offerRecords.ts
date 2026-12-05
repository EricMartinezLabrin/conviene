export type RawOffer = {
  eventId: string;
  observedAt: number;
  regionId: string;
  country: string;
  platform: string;
  serviceType: string;
  fareBasis: string;
  fare: string;
  pickupKm: number | null;
  tripKm: number | null;
  pickupMinutes: number | null;
  tripMinutes: number | null;
  state: string;
};
export type OfferRecord = {
  key: string;
  offer: RawOffer;
  offeredPerKm: string | null;
  offeredPerHour: string | null;
};
export type OfferRecordsPage = {
  total: number;
  unclassified: number;
  platforms: number;
  latestAt: number | null;
  items: OfferRecord[];
  nextCursor: string | null;
};
export const resultLimits = [10, 20, 50, 100, 500, 1000, 5000];
export function offerRecordsPath(
  limit: number,
  cursor: string | null = null,
  country = "",
  platform = "",
) {
  if (!Number.isInteger(limit) || limit < 1 || limit > 5000)
    throw Error("Elige entre 1 y 5000 resultados.");
  const params = new URLSearchParams({ limit: String(limit) });
  if (cursor) params.set("cursor", cursor);
  if (country) params.set("country", country);
  if (platform) params.set("platform", platform);
  return `/v1/admin/market/offers?${params}`;
}
export function knownTotal(
  first: number | null,
  second: number | null,
): number | null {
  return first === null || second === null ? null : first + second;
}
