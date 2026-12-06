package com.fadetechs.conviene.server

import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.testing.*
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import kotlin.test.*

class PlayCatalogTest {
    private fun document(): JsonObject = Json.parseToJsonElement("""{
      "productId":"conviene_premium","listings":[{"languageCode":"es-MX","title":"Premium"}],
      "basePlans":[
        {"basePlanId":"monthly","state":"ACTIVE","autoRenewingBasePlanType":{"billingPeriodDuration":"P1M","gracePeriodDuration":"P3D"},
         "regionalConfigs":[{"regionCode":"MX","newSubscriberAvailability":true,"price":{"currencyCode":"MXN","units":"99","nanos":500000000}},
                            {"regionCode":"CL","newSubscriberAvailability":true,"price":{"currencyCode":"CLP","units":"5000"}},
                            {"regionCode":"US","newSubscriberAvailability":false,"price":{"currencyCode":"USD","units":"5"}}]},
        {"basePlanId":"annual","state":"INACTIVE","autoRenewingBasePlanType":{"billingPeriodDuration":"P1Y"},
         "regionalConfigs":[{"regionCode":"MX","newSubscriberAvailability":true,"price":{"currencyCode":"MXN","units":"999"}}]},
        {"basePlanId":"future","state":"DRAFT","prepaidBasePlanType":{"billingPeriodDuration":"P1M"},"regionalConfigs":[]}
      ]} """).jsonObject
    private fun change(document: JsonObject = document(), amount: String = "123.45") = PlayPriceChange("monthly", "MX", amount, PlayCatalogPolicy.revision(document))

    @Test fun priceEditPreservesOtherRegionsPlansListingsAndRenewalSettings() {
        val original = document()
        val updated = PlayCatalogPolicy.change(original, change(original))
        assertEquals(original["listings"], updated["listings"])
        val old = original.getValue("basePlans").jsonArray
        val plans = updated.getValue("basePlans").jsonArray
        assertEquals(old[1], plans[1]); assertEquals(old[2], plans[2])
        assertEquals(old[0].jsonObject["autoRenewingBasePlanType"], plans[0].jsonObject["autoRenewingBasePlanType"])
        val regions = plans[0].jsonObject.getValue("regionalConfigs").jsonArray
        assertEquals(old[0].jsonObject.getValue("regionalConfigs").jsonArray.drop(1), regions.drop(1))
        assertEquals(true, regions[0].jsonObject.getValue("newSubscriberAvailability").jsonPrimitive.boolean)
        assertEquals("123.45", PlayCatalogPolicy.prices(updated, 100).prices.first().amount)
        assertFalse(PlayCatalogPolicy.prices(updated, 100).prices.last().available)
    }

    @Test fun rejectsStaleEditsInvalidMoneyAndUnknownPlans() {
        val doc = document()
        assertEquals(409, assertFailsWith<MarketFailure> { PlayCatalogPolicy.change(doc, change().copy(revision = "old")) }.status)
        for (amount in listOf("0", "-1", "1e3", "1,000", "1.234", "1000000000")) {
            assertFailsWith<IllegalArgumentException> { PlayCatalogPolicy.change(doc, change(amount = amount)) }
        }
        assertFailsWith<IllegalArgumentException> { PlayCatalogPolicy.change(doc, change().copy(regionCode = "CL", amount = "100.5")) }
        assertFailsWith<IllegalArgumentException> { PlayCatalogPolicy.change(doc, change().copy(basePlanId = "unknown")) }
        assertFailsWith<IllegalArgumentException> { PlayCatalogPolicy.change(doc, change().copy(regionCode = "US")) }
    }

    @Test fun concurrentEditsRejectStaleRevisionAndInvalidatePublicCache() = runBlocking {
        var remote = document()
        var patches = 0
        val service = PlayCatalog { method, path, body ->
            when (method) {
                "GET" -> remote
                "POST" -> { assertEquals("/pricing:convertRegionPrices", path); buildJsonObject { putJsonObject("regionVersion") { put("version", "2022/02") } } }
                else -> { assertTrue(path.contains("updateMask=basePlans")); assertTrue(path.contains("regionsVersion.version=2022%2F02")); patches++; remote = body!!; remote }
            }
        }
        val initial = service.prices()
        val input = change().copy(revision = initial.revision)
        val results = coroutineScope { listOf(async { runCatching { service.update(input) } }, async { runCatching { service.update(input) } }).map { it.await() } }
        assertEquals(1, results.count { it.isSuccess }); assertEquals(1, patches)
        assertEquals("123.45", service.prices().prices.first().amount)
    }

    @Test fun onlySuperadminCanReadOrWriteAdministrativePrices() = testApplication {
        var requests = 0
        application {
            subscriptionApi({ error("unused") }, { _, _, _ -> error("unused") }, { false }, "com.fadetechs.conviene", false)
            playCatalogApi(PlayCatalog { _, _, _ -> requests++; document() }) { header ->
                when (header) {
                    "Bearer admin" -> MarketPrincipal("user_admin", "admin")
                    "Bearer seller" -> MarketPrincipal("user_seller", "driver")
                    "Bearer viewer" -> MarketPrincipal("user_viewer", "viewer")
                    else -> throw MarketFailure(401, "AUTH_REQUIRED")
                }
            }
        }
        val path = "/v1/admin/commerce/play-prices"
        assertEquals(HttpStatusCode.Unauthorized, client.get(path).status)
        for (role in listOf("seller", "viewer")) {
            assertEquals(HttpStatusCode.Forbidden, client.get(path) { bearerAuth(role) }.status)
            assertEquals(HttpStatusCode.Forbidden, client.put(path) { bearerAuth(role); setBody("{}") }.status)
        }
        assertEquals(0, requests)
        assertEquals(HttpStatusCode.OK, client.get(path) { bearerAuth("admin") }.status)
        val public = client.get("/v1/catalog/prices")
        assertEquals(HttpStatusCode.OK, public.status)
        assertTrue(public.bodyAsText().contains("99.5"))
        val invalid = client.put(path) { bearerAuth("admin"); contentType(ContentType.Application.Json); setBody(Json.encodeToString(change(amount = "0"))) }
        assertEquals(HttpStatusCode.BadRequest, invalid.status)
    }

    @Test fun publicOutageDoesNotHammerGoogleOrReturnInventedPrices() = runBlocking {
        var requests = 0
        val service = PlayCatalog { _, _, _ -> requests++; throw MarketFailure(503, "PLAY_CATALOG_UNAVAILABLE") }
        repeat(3) { assertTrue(runCatching { service.prices() }.exceptionOrNull() is MarketFailure) }
        assertEquals(1, requests)
    }

    @Test fun disabledCatalogFailsWithoutFakePrices() = testApplication {
        application {
            subscriptionApi({ error("unused") }, { _, _, _ -> error("unused") }, { false }, "com.fadetechs.conviene", false)
            playCatalogApi(null, null)
        }
        assertEquals(HttpStatusCode.ServiceUnavailable, client.get("/v1/catalog/prices").status)
        assertEquals(HttpStatusCode.Unauthorized, client.put("/v1/admin/commerce/play-prices").status)
    }
}
