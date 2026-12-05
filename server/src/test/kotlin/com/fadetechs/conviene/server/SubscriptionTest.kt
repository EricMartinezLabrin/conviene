package com.fadetechs.conviene.server

import com.fadetechs.conviene.core.*
import io.ktor.client.request.*
import io.ktor.client.statement.bodyAsText
import io.ktor.http.*
import io.ktor.server.testing.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.*

class SubscriptionTest {
    @Test fun disabledBillingDoesNotVerifyGrantAccessOrAcknowledgeNotifications() = testApplication {
        application {subscriptionApi({error("Must not verify a purchase")},{_,_,_->error("Must not save a purchase")},{error("Must not contact Google")},"com.fadetechs.conviene",billingEnabled=false)}
        assertEquals(HttpStatusCode.OK,client.get("/health").status)
        for(path in listOf("/v1/purchases/verify","/v1/google/rtdn")) {
            val response=client.post(path){setBody("not even a valid request")}
            assertEquals(HttpStatusCode.ServiceUnavailable,response.status)
            assertEquals("BILLING_DISABLED",Json.decodeFromString<ApiError>(response.bodyAsText()).error)
        }
    }
    private fun response(state: String, product: String = PRODUCT) = """{"subscriptionState":"$state","acknowledgementState":"ACKNOWLEDGEMENT_STATE_PENDING","lineItems":[{"productId":"$product","expiryTime":"2030-01-01T00:00:00Z"}]}"""
    @Test fun policy() {
        for(state in listOf("ACTIVE", "IN_GRACE_PERIOD", "CANCELED")) assertTrue(SubscriptionPolicy.parse(response("SUBSCRIPTION_STATE_$state"), 1000).entitlement.active)
        for(state in listOf("PENDING", "ON_HOLD", "PAUSED", "EXPIRED", "PENDING_PURCHASE_CANCELED")) assertFalse(SubscriptionPolicy.parse(response("SUBSCRIPTION_STATE_$state"), 1000).entitlement.active)
        assertFalse(SubscriptionPolicy.parse(response("SUBSCRIPTION_STATE_ACTIVE"), 2_000_000_000_000).entitlement.active)
        assertFailsWith<IllegalArgumentException> { SubscriptionPolicy.parse(response("SUBSCRIPTION_STATE_ACTIVE", "other"), 1000) }
    }
    @Test fun hashDoesNotExposeToken() { assertEquals(64, PurchaseStore.hash("sensitive-purchase-token").length) }
    @Test fun verifyAndRejectUnauthenticatedNotifications() = testApplication {
        application { subscriptionApi({ SubscriptionPolicy.parse(response("SUBSCRIPTION_STATE_ACTIVE"), 1000) }, { _, p, _ -> p.entitlement }, { it == "Bearer valid" }, "com.fadetechs.conviene") }
        val result = client.post("/v1/purchases/verify") { contentType(ContentType.Application.Json); setBody(Json.encodeToString(PurchaseRequest("test-token-long", PRODUCT))) }
        assertEquals(HttpStatusCode.OK, result.status)
        assertEquals(HttpStatusCode.Unauthorized, client.post("/v1/google/rtdn") { setBody("{}") }.status)
        assertEquals(HttpStatusCode.BadRequest, client.post("/v1/purchases/verify") { setBody(Json.encodeToString(PurchaseRequest("test-token-long", "other"))) }.status)
    }
    @Test fun rateLimit() { val limit = RateLimit(); repeat(30) { assertTrue(limit.allow("client", 1000)) }; assertFalse(limit.allow("client", 1000)); assertTrue(limit.allow("client", 62_000)) }
}
