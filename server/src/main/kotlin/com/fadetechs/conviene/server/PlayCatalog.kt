package com.fadetechs.conviene.server

import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import java.math.BigDecimal
import java.security.MessageDigest
import java.net.URLEncoder

@Serializable data class PlayPrice(val basePlanId: String, val regionCode: String, val currency: String,
    val amount: String, val billingPeriod: String, val available: Boolean)
@Serializable data class PlayPrices(val productId: String = PRODUCT, val prices: List<PlayPrice>, val revision: String, val checkedAt: Long)
@Serializable data class PlayPriceChange(val basePlanId: String, val regionCode: String, val amount: String, val revision: String)

/** Play owns both prices and availability. No second price table or client-supplied currency. */
internal object PlayCatalogPolicy {
    private val currencies = mapOf("MX" to "MXN", "CL" to "CLP")
    private val periods = mapOf("monthly" to "P1M", "annual" to "P1Y")
    fun revision(document: JsonObject): String = MessageDigest.getInstance("SHA-256")
        .digest(document.toString().toByteArray()).joinToString("") { "%02x".format(it) }
    fun prices(document: JsonObject, now: Long): PlayPrices {
        require(document["productId"]?.jsonPrimitive?.content == PRODUCT)
        val prices = document["basePlans"]?.jsonArray.orEmpty().flatMap { element ->
            val plan = element.jsonObject
            val id = plan["basePlanId"]?.jsonPrimitive?.content ?: ""
            val period = plan["autoRenewingBasePlanType"]?.jsonObject?.get("billingPeriodDuration")?.jsonPrimitive?.content
            if (period != periods[id] || id !in periods) return@flatMap emptyList()
            plan["regionalConfigs"]?.jsonArray.orEmpty().mapNotNull { regional ->
                val region = regional.jsonObject
                val country = region["regionCode"]?.jsonPrimitive?.content ?: return@mapNotNull null
                if (country !in currencies) return@mapNotNull null
                val money = region["price"]?.jsonObject ?: return@mapNotNull null
                val currency = money["currencyCode"]?.jsonPrimitive?.content
                require(currency == currencies[country])
                val amount = (money["units"]?.jsonPrimitive?.content ?: "0").toBigDecimal()
                    .add(BigDecimal(money["nanos"]?.jsonPrimitive?.content ?: "0").movePointLeft(9))
                PlayPrice(id, country, currency!!, amount.stripTrailingZeros().toPlainString(), period!!,
                    plan["state"]?.jsonPrimitive?.content == "ACTIVE" && region["newSubscriberAvailability"]?.jsonPrimitive?.booleanOrNull == true)
            }
        }
        return PlayPrices(prices = prices, revision = revision(document), checkedAt = now)
    }
    fun change(document: JsonObject, input: PlayPriceChange): JsonObject {
        require(input.basePlanId in periods && input.regionCode in currencies)
        require(input.amount.matches(Regex("[0-9]{1,9}(\\.[0-9]{1,2})?")))
        val amount = input.amount.toBigDecimal()
        require(amount > BigDecimal.ZERO && (input.regionCode != "CL" || amount.stripTrailingZeros().scale() <= 0))
        if (input.revision != revision(document)) throw MarketFailure(409, "PLAY_PRICE_CONFLICT")
        require(prices(document, 0).prices.any { it.basePlanId == input.basePlanId && it.regionCode == input.regionCode })
        val plans = document.getValue("basePlans").jsonArray.map { element ->
            val plan = element.jsonObject
            if (plan["basePlanId"]?.jsonPrimitive?.content != input.basePlanId) element else {
                val regions = plan.getValue("regionalConfigs").jsonArray.map { regional ->
                    val region = regional.jsonObject
                    if (region["regionCode"]?.jsonPrimitive?.content != input.regionCode) regional else JsonObject(region + ("price" to buildJsonObject {
                        put("currencyCode", currencies.getValue(input.regionCode))
                        put("units", amount.toLong().toString())
                        put("nanos", amount.remainder(BigDecimal.ONE).movePointRight(9).intValueExact())
                    }))
                }
                JsonObject(plan + ("regionalConfigs" to JsonArray(regions)))
            }
        }
        return JsonObject(document + ("basePlans" to JsonArray(plans)))
    }
}

class PlayCatalog(private val request: suspend (String, String, JsonObject?) -> JsonObject) {
    private val mutex = Mutex()
    private var cached: PlayPrices? = null
    private var retryAfter = 0L
    private val path = "/subscriptions/$PRODUCT"
    suspend fun prices(fresh: Boolean = false): PlayPrices = mutex.withLock {
        val now = System.currentTimeMillis()
        cached?.takeIf { !fresh && now - it.checkedAt < 60_000 }?.let { return@withLock it }
        if (!fresh && now < retryAfter) throw MarketFailure(503, "PLAY_CATALOG_UNAVAILABLE")
        try {
            PlayCatalogPolicy.prices(request("GET", path, null), System.currentTimeMillis()).also { cached = it; retryAfter = 0 }
        } catch (error: CancellationException) { throw error }
        catch (error: Exception) {
            // An outage must not turn every public page view into a quota-limited Google request.
            retryAfter = System.currentTimeMillis() + 30_000
            throw error
        }
    }
    suspend fun update(input: PlayPriceChange): PlayPrices = mutex.withLock {
        val current = request("GET", path, null)
        val updated = PlayCatalogPolicy.change(current, input)
        // Discover Google's current region version; conversion is read-only and its prices are not applied.
        val conversion = request("POST", "/pricing:convertRegionPrices", buildJsonObject {
            putJsonObject("price") { put("currencyCode", "USD"); put("units", "1") }
        })
        val version = conversion.getValue("regionVersion").jsonObject.getValue("version").jsonPrimitive.content
        require(version.isNotBlank() && version.length <= 64)
        // basePlans is repeated: preserve every plan, region, availability flag, offer tag and renewal setting.
        cached = null
        val result = request("PATCH", "$path?updateMask=basePlans&regionsVersion.version=${URLEncoder.encode(version, Charsets.UTF_8)}", updated)
        PlayCatalogPolicy.prices(result, System.currentTimeMillis()).also { cached = it; retryAfter = 0 }
    }
}

fun Application.playCatalogApi(catalog: PlayCatalog?, authenticate: ((String?) -> MarketPrincipal)?) {
    val writes = RateLimit()
    routing {
        get("/v1/catalog/prices") {
            val service = catalog ?: throw MarketFailure(503, "PLAY_CATALOG_DISABLED")
            call.response.header(HttpHeaders.CacheControl, "no-store")
            call.respond(service.prices())
        }
        route("/v1/admin/commerce/play-prices") {
            fun ApplicationCall.admin(): MarketPrincipal {
                val who = authenticate?.invoke(request.headers[HttpHeaders.Authorization]) ?: throw MarketFailure(401, "AUTH_REQUIRED")
                if (who.role != "admin") throw MarketFailure(403, "SUPERADMIN_REQUIRED")
                if (!writes.allow(who.subject, System.currentTimeMillis())) throw MarketFailure(429, "RATE_LIMIT")
                return who
            }
            get {
                call.admin()
                call.response.header(HttpHeaders.CacheControl, "no-store")
                call.respond((catalog ?: throw MarketFailure(503, "PLAY_CATALOG_DISABLED")).prices(fresh = true))
            }
            put {
                val who = call.admin()
                val service = catalog ?: throw MarketFailure(503, "PLAY_CATALOG_DISABLED")
                val input = call.marketBody<PlayPriceChange>()
                val result = service.update(input)
                environment.log.info("Play base price updated actor={} plan={} region={} amount={}", who.subject, input.basePlanId, input.regionCode, input.amount)
                call.response.header(HttpHeaders.CacheControl, "no-store")
                call.respond(result)
            }
        }
    }
}
