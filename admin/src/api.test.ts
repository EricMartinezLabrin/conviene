import { test } from "node:test";
import assert from "node:assert/strict";
import { ApiFailure, makeApi } from "./api.ts";
import { recentDayFilters } from "./analytics.ts";
import { activityDays, pagesFor } from "./dashboard.ts";
import { knownTotal, offerRecordsPath, resultLimits } from "./offerRecords.ts";

test("notifications are available to commercial roles and setup failures use product language", async () => {
  for (const role of ["SUPERADMIN", "LEADER", "SELLER"] as const) assert.ok(pagesFor({subject:"user_test",role}).some(page => page.id === "notifications"));
  const original = globalThis.fetch;
  try {
    const api = makeApi("https://example.test", async () => "session");
    for (const code of ["PUSH_DISABLED", "PUSH_NO_RECIPIENTS", "PUSH_REQUEST_CONFLICT", "PUSH_AUDIENCE_TOO_LARGE"]) {
      globalThis.fetch = async () => new Response(JSON.stringify({error:code}), {status:409});
      await assert.rejects(() => api("/v1/admin/notifications", "POST", {}), error => {
        assert.ok(error instanceof Error);
        assert.doesNotMatch(error.message, /firebase|fcm|credentials|_KEY|_ID/i);
        return true;
      });
    }
  } finally { globalThis.fetch = original; }
});

test("team removal failures explain protected accounts dependencies and explicit restoration", async () => {
  const original = globalThis.fetch;
  try {
    const api=makeApi("https://example.com",async()=>"session");
    for (const [code,expected] of [
      ["TEAM_HAS_MEMBERS",/miembros a cargo.*desactivados/],
      ["MEMBER_REMOVAL_FORBIDDEN",/propio acceso.*administración general/],
      ["STAFF_REMOVED",/Invitar miembro/],
      ["MEMBER_NOT_FOUND",/Actualiza el equipo/],
    ] as const) {
      globalThis.fetch=async()=>new Response(JSON.stringify({error:code}),{status:409});
      await assert.rejects(()=>api("/v1/admin/commerce/team/user_example","DELETE"),expected);
    }
  } finally {globalThis.fetch=original;}
});

test("invitation and catalog failures use product language without exposing provider configuration", async () => {
  const original = globalThis.fetch;
  try {
    for (const code of ["CLERK_INVITATIONS_DISABLED", "CLERK_DIRECTORY_UNAVAILABLE", "CLERK_INVITATION_RATE_LIMIT", "CLERK_INVITATION_CONFLICT", "PLAY_CATALOG_DISABLED", "PLAY_CATALOG_UNAVAILABLE"]) {
      globalThis.fetch = async () => new Response(JSON.stringify({ error: code }), { status: 503 });
      const api = makeApi("https://example.com", async () => "session");
      await assert.rejects(() => api("/v1/admin/commerce/invitations", "POST", { name: "Ana", email: "ana@example.test" }), error => {
        assert.ok(error instanceof Error);
        assert.doesNotMatch(error.message, /clerk|google|play|BILLING_ENABLED|SECRET_KEY|user[_ ]id/i);
        return true;
      });
    }
  } finally { globalThis.fetch = original; }
});

test("pending team access gives a one-minute retry and sales lookup preserves a typed missing result", async () => {
  const original = globalThis.fetch;
  try {
    const api=makeApi("https://example.com",async () => "session");
    globalThis.fetch=async () => new Response(JSON.stringify({ error: "COMMERCIAL_ACCESS_REQUIRED" }),{ status: 403 });
    await assert.rejects(() => api("/v1/admin/commerce/me"), /vuelve a intentarlo en 1 minuto/);
    globalThis.fetch=async () => new Response(JSON.stringify({ error: "SALES_EMAIL_NOT_FOUND" }),{ status: 404 });
    await assert.rejects(() => api("/v1/admin/commerce/sales/customer","POST",{ email: "missing@example.test" }), e => {
      assert.ok(e instanceof ApiFailure); assert.equal(e.code,"SALES_EMAIL_NOT_FOUND"); return true;
    });
    globalThis.fetch=async () => new Response(JSON.stringify({ error: "GIFT_DAYS_LIMIT" }),{ status: 400 });
    await assert.rejects(() => api("/v1/admin/commerce/sales","POST",{}), /máximo 30 días/);
  } finally { globalThis.fetch=original; }
});

test("session and network failures cannot expose dependency errors in the interface", async () => {
  const original = globalThis.fetch;
  try {
    const unavailableSession = makeApi("https://example.com", async () => { throw new Error("Clerk SDK internal error"); });
    await assert.rejects(() => unavailableSession("/v1/admin/commerce/me"), { message: "No se pudo comprobar tu sesión. Vuelve a iniciar sesión." });
    globalThis.fetch = async () => { throw new Error("Dependency transport failure"); };
    const api = makeApi("https://example.com", async () => "session");
    await assert.rejects(() => api("/v1/admin/commerce/me"), { message: "No se pudo conectar con Conviene. Revisa tu conexión y vuelve a intentar." });
  } finally { globalThis.fetch = original; }
});

test("raw inventory starts unfiltered and supports all requested page sizes", () => {
  assert.equal(offerRecordsPath(50), "/v1/admin/market/offers?limit=50");
  for (const size of [10, 20, 50, 100, 1000, 5000]) {
    assert.ok(resultLimits.includes(size));
    assert.ok(offerRecordsPath(size).includes("limit=" + size));
  }
  assert.equal(
    offerRecordsPath(20, "opaque+cursor", "MX", "DIDI"),
    "/v1/admin/market/offers?limit=20&cursor=opaque%2Bcursor&country=MX&platform=DIDI",
  );
  for (const invalid of [0, 5001, 1.5, NaN])
    assert.throws(() => offerRecordsPath(invalid));
  assert.equal(knownTotal(null, 9), null);
  assert.equal(knownTotal(1, null), null);
  assert.equal(knownTotal(1, 9), 10);
});

test("dashboard navigation preserves role scopes and hides global data from commercial staff", () => {
  const pages = (role: "SUPERADMIN" | "LEADER" | "SELLER") =>
    pagesFor({ subject: "user_test", role, country: "MX" }).map((p) => p.id);
  assert.equal(pages("SUPERADMIN")[0], "market");
  assert.ok(pages("SUPERADMIN").includes("audit"));
  assert.ok(pages("SUPERADMIN").includes("play-prices"));
  assert.ok(pages("LEADER").includes("country"));
  assert.ok(pages("LEADER").includes("team"));
  assert.ok(pages("LEADER").includes("sales-statistics"));
  assert.ok(pages("SUPERADMIN").includes("sales-statistics"));
  for (const role of ["LEADER", "SELLER"] as const)
    for (const globalPage of [
      "receipts",
      "operations",
      "policy",
      "regions",
      "audit",
      "play-prices",
    ])
      assert.ok(!pages(role).includes(globalPage));
  assert.ok(!pages("SELLER").includes("team"));
  assert.deepEqual(pages("SELLER"), ["overview", "sales", "customers", "notifications"]);
});

test("dashboard activity counts loaded non-voided records without treating money as a shared currency", () => {
  const today = new Date(2026, 11, 4, 12);
  const days = activityDays(
    [
      { createdAt: +today },
      { createdAt: +today, voidedAt: +today },
      { createdAt: +new Date(2026, 11, 3, 23, 59) },
      { createdAt: +new Date(2026, 10, 1) },
    ],
    today,
  );
  assert.equal(days.length, 7);
  assert.equal(days[6].count, 1);
  assert.equal(days[5].count, 1);
  assert.equal(
    days.reduce((n, d) => n + d.count, 0),
    2,
  );
});

test("trend includes today UTC, including exactly at midnight, and preserves cohort filters", () => {
  for (const now of ["2026-12-04T00:00:00Z", "2026-12-04T23:59:59Z"]) {
    const rows = recentDayFilters(
      { platform: "DIDI", regionId: "mx-tampico" },
      new Date(now),
    );
    assert.equal(rows.length, 7);
    assert.equal(
      new Date(rows[0].from).toISOString(),
      "2026-11-28T00:00:00.000Z",
    );
    assert.equal(
      new Date(rows[6].from).toISOString(),
      "2026-12-04T00:00:00.000Z",
    );
    assert.equal(
      new Date(rows[6].until).toISOString(),
      "2026-12-05T00:00:00.000Z",
    );
    rows.forEach((row, i) => {
      assert.equal(row.until - row.from, 86400000);
      if (i) assert.equal(rows[i - 1].until, row.from);
    });
    assert.equal((rows[0] as Record<string, unknown>).platform, "DIDI");
    assert.equal((rows[0] as Record<string, unknown>).regionId, "mx-tampico");
  }
});

test("rejects insecure and credential-bearing API endpoints", () => {
  for (const base of [
    "http://api.example.com",
    "https://user:pass@example.com",
    "https://example.com?secret=1",
  ])
    assert.throws(() => makeApi(base, async () => "token"));
});
test("requires a fresh session and never sends unauthenticated requests", async () => {
  const api = makeApi("https://example.com", async () => null);
  await assert.rejects(() => api("/v1/admin/market/health"), /Inicia sesión/);
});
test("sends bearer token, bounded route and typed body without exposing secrets in URL", async () => {
  const original = globalThis.fetch;
  try {
    globalThis.fetch = async (input, init) => {
      assert.equal(input, "https://example.com/v1/admin/market/policy");
      assert.equal(
        (init?.headers as Record<string, string>).Authorization,
        "Bearer current-token",
      );
      assert.equal(init?.redirect, "error");
      assert.equal(init?.body, JSON.stringify({ rawDays: 30 }));
      return new Response('{"rawDays":30}', { status: 200 });
    };
    const api = makeApi("https://example.com", async () => "current-token");
    assert.deepEqual(
      await api("/v1/admin/market/policy", "PUT", { rawDays: 30 }),
      { rawDays: 30 },
    );
    await assert.rejects(() => api("/v1/../secrets"), /Ruta inválida/);
  } finally {
    globalThis.fetch = original;
  }
});
test("server authorization cannot be bypassed by a visible button", async () => {
  const original = globalThis.fetch;
  try {
    globalThis.fetch = async () => new Response("{}", { status: 403 });
    await assert.rejects(
      () =>
        makeApi("https://example.com", async () => "viewer")(
          "/v1/admin/market/policy",
          "PUT",
          {},
        ),
      /no tiene permiso/,
    );
  } finally {
    globalThis.fetch = original;
  }
});
