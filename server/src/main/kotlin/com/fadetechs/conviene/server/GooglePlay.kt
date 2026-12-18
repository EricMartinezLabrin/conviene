package com.fadetechs.conviene.server

import com.fadetechs.conviene.core.Entitlement
import com.google.auth.oauth2.GoogleCredentials
import com.google.auth.oauth2.ServiceAccountCredentials
import com.google.auth.oauth2.TokenVerifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.net.URI
import java.net.URLEncoder
import java.net.http.*
import java.time.Duration
import java.time.Instant

private val json = Json { ignoreUnknownKeys = true }
const val PRODUCT = "conviene_premium"

data class VerifiedPurchase(val entitlement: Entitlement, val product: String, val needsAcknowledgement: Boolean,
    val accountHash: String? = null, val kind: String = "UNKNOWN", val promotion: Boolean = false, val testPurchase: Boolean = false) {
    fun forAccount(subject: String): VerifiedPurchase {
        val expected = PurchaseStore.hash(subject)
        if (accountHash != null && accountHash != expected) throw MarketFailure(409, "PURCHASE_ACCOUNT_CONFLICT")
        return copy(accountHash = expected)
    }
}

object SubscriptionPolicy {
    fun parse(body: String, now: Long): VerifiedPurchase {
        val root = json.parseToJsonElement(body).jsonObject
        val state = root["subscriptionState"]?.jsonPrimitive?.content ?: "UNKNOWN"
        val matching = root["lineItems"]?.jsonArray.orEmpty().map { it.jsonObject }.filter { it["productId"]?.jsonPrimitive?.content == PRODUCT }
        require(matching.isNotEmpty()) { "Unexpected subscription product" }
        val expiry = matching.mapNotNull { it["expiryTime"]?.jsonPrimitive?.content?.let { time -> runCatching { Instant.parse(time).toEpochMilli() }.getOrNull() } }.maxOrNull() ?: 0L
        val active = state in setOf("SUBSCRIPTION_STATE_ACTIVE", "SUBSCRIPTION_STATE_IN_GRACE_PERIOD", "SUBSCRIPTION_STATE_CANCELED") && expiry > now
        val current = matching.maxByOrNull { item -> item["expiryTime"]?.jsonPrimitive?.contentOrNull?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() } ?: 0L }!!
        val phase = current["offerPhase"] as? JsonObject
        val kind = when {
            phase?.get("freeTrial") is JsonObject -> "TRIAL"
            phase?.get("basePrice") is JsonObject || phase?.get("introductoryPrice") is JsonObject -> "SALE"
            else -> "UNKNOWN"
        }
        val accountHash = (root["externalAccountIdentifiers"] as? JsonObject)
            ?.get("obfuscatedExternalAccountId")?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.matches(Regex("[a-f0-9]{64}")) }
        return VerifiedPurchase(Entitlement(active, expiry, now, state), PRODUCT,
            active && root["acknowledgementState"]?.jsonPrimitive?.content == "ACKNOWLEDGEMENT_STATE_PENDING",
            accountHash, kind, (current["signupPromotion"] as? JsonObject)?.let { it["oneTimeCode"] is JsonObject || it["vanityCode"] is JsonObject } == true,
            root["testPurchase"] is JsonObject)
    }
}

class GooglePlay(private val packageName: String, credentialsFile: String? = null) {
    private val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NEVER).build()
    private val credentials = (if(credentialsFile==null) GoogleCredentials.getApplicationDefault()
        else java.nio.file.Files.newInputStream(java.nio.file.Path.of(credentialsFile)).use {ServiceAccountCredentials.fromStream(it)})
        .createScoped("https://www.googleapis.com/auth/androidpublisher")
    private fun path(value: String) = URLEncoder.encode(value, Charsets.UTF_8)
    private fun request(url: String): HttpRequest.Builder {
        synchronized(credentials) { credentials.refreshIfExpired() }
        return HttpRequest.newBuilder(URI(url)).timeout(Duration.ofSeconds(20))
            .header("Authorization", "Bearer ${credentials.accessToken.tokenValue}")
            .header("Content-Type", "application/json")
    }
    internal suspend fun catalogRequest(method: String, suffix: String, body: JsonObject? = null): JsonObject = withContext(Dispatchers.IO) {
        val base = "https://androidpublisher.googleapis.com/androidpublisher/v3/applications/${path(packageName)}"
        val response = client.send(request(base + suffix).method(method,
            body?.let { HttpRequest.BodyPublishers.ofString(it.toString()) } ?: HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString())
        if (response.statusCode() !in 200..299) throw MarketFailure(503, "PLAY_CATALOG_UNAVAILABLE")
        json.parseToJsonElement(response.body()).jsonObject
    }
    suspend fun verify(token: String): VerifiedPurchase = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        val base = "https://androidpublisher.googleapis.com/androidpublisher/v3/applications/${path(packageName)}"
        val response = client.send(request("$base/purchases/subscriptionsv2/tokens/${path(token)}").GET().build(), HttpResponse.BodyHandlers.ofString())
        check(response.statusCode() == 200) { "Google Play verification unavailable or rejected" }
        val value = SubscriptionPolicy.parse(response.body(), startedAt)
        if (value.needsAcknowledgement) {
            val ack = client.send(request("$base/purchases/subscriptions/$PRODUCT/tokens/${path(token)}:acknowledge")
                .POST(HttpRequest.BodyPublishers.ofString("{}" )).build(), HttpResponse.BodyHandlers.discarding())
            check(ack.statusCode() in 200..299) { "Google Play acknowledgement unavailable" }
        }
        value
    }
}

class PubSubAuth(audience: String, private val serviceAccount: String) {
    private val verifier = TokenVerifier.newBuilder().setAudience(audience).setIssuer("https://accounts.google.com").build()
    fun accepts(header: String?): Boolean = runCatching {
        require(header?.startsWith("Bearer ") == true)
        val payload = verifier.verify(header!!.removePrefix("Bearer ")).payload
        payload["email"] == serviceAccount && payload["email_verified"].toString() == "true"
    }.getOrDefault(false)
}
