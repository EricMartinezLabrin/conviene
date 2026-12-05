import test from "node:test";
import assert from "node:assert/strict";
import { readConfig, launchErrors } from "../src/config.mjs";
import { legalPolicy, legalPublicationErrors } from "../src/legal-policy.mjs";

test("missing launch destinations remain empty instead of advertising an unpublished listing", () => {
  const config = readConfig({});
  assert.equal(config.playUrl, "");
  assert.equal(config.apkUrl, "");
  assert.ok(launchErrors(config).includes("PUBLIC_LEGAL_COUNTRY"));
  assert.equal(config.appPrivacyUrl, "/privacidad-app/");
  assert.equal(config.deletionUrl, "/eliminar-cuenta/");
});
test("rejects executable, insecure and credential-bearing URLs", () => {
  for (const url of [
    "javascript:alert(1)",
    "http://example.com",
    "https://a:b@example.com",
    "https://localhost",
    "https://127.0.0.1",
  ]) {
    assert.throws(() => readConfig({ PUBLIC_APK_URL: url }));
  }
});
test("Google Play purchase buttons cannot route to another package or host", () => {
  for (const url of [
    "https://play.google.com/store/apps/details?id=other",
    "https://example.com/store/apps/details?id=com.fadetechs.conviene",
  ]) {
    assert.throws(() => readConfig({ PUBLIC_PLAY_STORE_URL: url }));
  }
  assert.ok(
    readConfig({
      PUBLIC_PLAY_STORE_URL:
        "https://play.google.com/store/apps/details?id=com.fadetechs.conviene",
    }).playUrl,
  );
});
test("tracker identifiers and email cannot inject scripts or mail headers", () => {
  assert.throws(() =>
    readConfig({ PUBLIC_GA_MEASUREMENT_ID: 'G-123" onload="alert(1)' }),
  );
  assert.throws(() => readConfig({ PUBLIC_META_PIXEL_ID: "123<script>" }));
  assert.throws(() =>
    readConfig({ PUBLIC_SUPPORT_EMAIL: "x@example.com?bcc=other@example.com" }),
  );
});
test("launch requires legal, purchase, support and site configuration", () => {
  const config = readConfig({
    PUBLIC_SITE_URL: "https://conviene.example",
    PUBLIC_PLAY_STORE_URL:
      "https://play.google.com/store/apps/details?id=com.fadetechs.conviene",
    PUBLIC_APP_PRIVACY_URL: "https://conviene.example/app-privacy/",
    PUBLIC_ACCOUNT_DELETION_URL: "https://conviene.example/delete/",
    PUBLIC_SUPPORT_EMAIL: "support@example.com",
    PUBLIC_LEGAL_OWNER: "Example",
    PUBLIC_LEGAL_COUNTRY: "México",
  });
  assert.ok(
    launchErrors(config).includes("src/legal-policy.mjs: requestHandling"),
  );
  assert.ok(
    launchErrors(config).every((error) =>
      error.startsWith("src/legal-policy.mjs:"),
    ),
  );
  const original = { ...legalPolicy };
  try {
    for (const field of Object.keys(legalPolicy))
      if (!legalPolicy[field])
        legalPolicy[field] = "Texto aprobado para pruebas";
    assert.deepEqual(launchErrors(config), []);
    assert.deepEqual(legalPublicationErrors(config), []);
  } finally {
    Object.assign(legalPolicy, original);
  }
  assert.throws(() =>
    readConfig({ PUBLIC_SITE_URL: "https://example.com/path?x=y" }),
  );
});

test("local legal URLs follow the final origin without needing separate deployments", () => {
  const config = readConfig({ PUBLIC_SITE_URL: "https://conviene.example" });
  assert.equal(
    config.appPrivacyUrl,
    "https://conviene.example/privacidad-app/",
  );
  assert.equal(config.deletionUrl, "https://conviene.example/eliminar-cuenta/");
});
