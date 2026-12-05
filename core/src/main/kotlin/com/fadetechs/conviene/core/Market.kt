@file:kotlinx.serialization.UseSerializers(DecimalSerializer::class)
package com.fadetechs.conviene.core

import java.math.BigDecimal
import java.math.MathContext
import java.time.*
import java.util.UUID
import kotlinx.serialization.Serializable

const val MARKET_VERSION = 1
@Serializable data class MarketRegion(val id: String, val country: Country, val name: String, val timeZone: String)
val initialRegions = listOf(
    MarketRegion("mx-tampico", Country.MX, "Tampico", "America/Mexico_City"),
    MarketRegion("mx-cdmx", Country.MX, "Ciudad de México", "America/Mexico_City"),
    MarketRegion("mx-guadalajara", Country.MX, "Guadalajara", "America/Mexico_City"),
    MarketRegion("mx-monterrey", Country.MX, "Monterrey", "America/Monterrey"),
    MarketRegion("cl-santiago", Country.CL, "Santiago", "America/Santiago"),
    MarketRegion("cl-valparaiso", Country.CL, "Valparaíso", "America/Santiago"),
    MarketRegion("cl-concepcion", Country.CL, "Concepción", "America/Santiago")
)
@Serializable enum class MarketState { RECEIVED, ACCEPTED_CONFIRMED, COMPLETED_CONFIRMED }
@Serializable enum class MarketMetric { OFFER_PER_KM, OFFER_PER_HOUR, SHIFT_REVENUE_PER_HOUR }
@Serializable enum class Availability { AVAILABLE, INSUFFICIENT, MISSING, STALE, UNSUPPORTED }
@Serializable enum class MarketSource { PROVISIONAL, EXTERNAL_NATIONAL, NATIONAL, BLENDED, LOCAL }
@Serializable data class ContributionConsent(val enabled: Boolean, val regionId: String?, val version: String? = null,val enabledAt:Long?=null)
@Serializable data class MarketOffer(
    val eventId: String, val revision: Long, val observedAt: Long, val regionId: String,
    val country: Country, val platform: Platform, val serviceType: ServiceType,
    val fareBasis: FareBasis, val fare: BigDecimal, val pickupKm: Double?, val tripKm: Double?,
    val pickupMinutes: Double?, val tripMinutes: Double?, val state: MarketState = MarketState.RECEIVED
) {
    val kilometres get() = if(pickupKm != null && tripKm != null) pickupKm + tripKm else null
    val minutes get() = if(pickupMinutes != null && tripMinutes != null) pickupMinutes + tripMinutes else null
    fun validate(now: Long, region: MarketRegion) {
        UUID.fromString(eventId)
        require(revision > 0 && country == region.country && regionId == region.id)
        require(country != Country.CL || platform != Platform.DIDI)
        require(observedAt in (now - 7 * 86_400_000L)..(now + 300_000L)) { "La oferta está fuera del periodo de recepción" }
        require(fare > BigDecimal.ZERO && fare <= decimal("100000000") && fare.scale() <= 6)
        require(listOfNotNull(pickupKm, tripKm).all { it.isFinite() && it in 0.0..2000.0 })
        require(listOfNotNull(pickupMinutes, tripMinutes).all { it.isFinite() && it in 0.0..2880.0 })
        require(kilometres == null || kilometres!! > 0)
        require(minutes == null || minutes!! > 0)
    }
    fun ratio(metric: MarketMetric): BigDecimal? = when(metric) {
        MarketMetric.OFFER_PER_KM -> kilometres?.takeIf { it > 0 }?.let { fare.divide(BigDecimal.valueOf(it), MathContext.DECIMAL128) }
        MarketMetric.OFFER_PER_HOUR -> minutes?.takeIf { it > 0 }?.let { (fare * BigDecimal(60)).divide(BigDecimal.valueOf(it), MathContext.DECIMAL128) }
        MarketMetric.SHIFT_REVENUE_PER_HOUR -> null
    }
    fun localTime(region: MarketRegion): ZonedDateTime = Instant.ofEpochMilli(observedAt).atZone(ZoneId.of(region.timeZone))
}
@Serializable data class OfferBatch(val consentVersion: String, val offers: List<MarketOffer>)
@Serializable data class BatchReceipt(val accepted: Int, val duplicates: Int)
@Serializable data class MarketPolicy(
    val rawDays: Int = 30, val hourlyDays: Int = 90, val dailyMonths: Int = 12, val monthlyYears: Int = 5,
    val minimumOffers: Int = 100, val minimumAccounts: Int = 10,
    val localOffers: Int = 1000, val localAccounts: Int = 30, val localDays: Int = 7,
    val windowDays: Int = 28, val dailyAccountCap: Int = 200, val warningPercent: BigDecimal = decimal("20"), val minimumRegions:Int=3
) {
    fun validate() {
        require(rawDays in 8..90 && hourlyDays in rawDays..365 && dailyMonths in 3..36 && monthlyYears in 1..10)
        require(minimumOffers in 10..100000 && minimumAccounts in 5..1000)
        require(localOffers >= minimumOffers && localAccounts >= minimumAccounts && localDays in 1..28)
        require(windowDays in 7..28 && dailyAccountCap in 10..1000 && warningPercent in BigDecimal.ZERO..decimal("1000") && warningPercent.scale() in -6..6)
        require(minimumRegions in 2..50)
    }
}
@Serializable data class MarketReference(
    val id: String = UUID.randomUUID().toString(), val country: Country, val platform: Platform,
    val serviceType: ServiceType, val fareBasis: FareBasis, val metric: MarketMetric,
    val value: BigDecimal, val source: String, val sourceUrl: String,
    val methodology: String, val validFrom: Long, val validUntil: Long,
    val provisional: Boolean = true, val published: Boolean = false,
    val scope: String = "NATIONAL", val confidence: String = "LOW"
) {
    fun validate() {
        UUID.fromString(id)
        require(country != Country.CL || platform != Platform.DIDI)
        require(value > BigDecimal.ZERO && value<=decimal("1000000000000") && value.scale() in -6..6 && validUntil > validFrom && scope == "NATIONAL")
        require(validFrom>=0 && validUntil<=4102444800000L)
        require(source.length in 3..300 && methodology.length in 20..4000)
        require(confidence in setOf("LOW", "MEDIUM", "HIGH"))
        if(!provisional) require(java.net.URI(sourceUrl).let { it.scheme == "https" && it.host != null })
        require(fareBasis != FareBasis.UNKNOWN)
    }
}
@Serializable data class AnalyticsFilter(
    val country: Country, val platform: Platform, val metric: MarketMetric,
    val from: Long, val until: Long, val regionId: String? = null,
    val serviceType: ServiceType = ServiceType.UNKNOWN, val fareBasis: FareBasis = FareBasis.DRIVER_PAYMENT,
    val hour: Int? = null, val weekday: Int? = null, val percentile: Int = 50,
    val granularity: String = "DAY", val state: MarketState? = null
) {
    fun validate() {
        require(from>=0 && until<=4102444800000L && until > from && until - from <= 366L * 5 * 86_400_000L)
        require(hour == null || hour in 0..23); require(weekday == null || weekday in 1..7)
        require(percentile in 1..99 && granularity in setOf("HOUR", "DAY", "MONTH"))
        require(regionId == null || regionId.matches(Regex(country.name.lowercase()+"-[a-z0-9-]{1,60}")))
        require(country != Country.CL || platform != Platform.DIDI)
        require(fareBasis != FareBasis.UNKNOWN)
    }
}
@Serializable data class AnalyticsResult(
    val filter: AnalyticsFilter, val availability: Availability,
    val source: MarketSource? = null, val sampleSize: Long = 0, val contributors: Int = 0,
    val median: BigDecimal? = null, val percentileValue: BigDecimal? = null,
    val meanOfRatios: BigDecimal? = null, val ratioOfTotals: BigDecimal? = null,
    val percentileLower: BigDecimal? = null, val percentileUpper: BigDecimal? = null,
    val updatedAt: Long? = null, val confidence: String = "LOW", val approximate: Boolean = true,
    val metricVersion: Int = MARKET_VERSION, val currency: String = filter.country.currency,
    val limitations: List<String> = emptyList(), val reference: MarketReference? = null,
    val excluded: Long = 0, val minimum: BigDecimal? = null, val maximum: BigDecimal? = null,val warningPercent:BigDecimal=decimal("20")
)
@Serializable data class MarketWarning(val percentAbove: BigDecimal, val required: BigDecimal, val reference: BigDecimal, val message: String)
object MarketRecommendations {
    fun warning(required: BigDecimal, result: AnalyticsResult, policy: MarketPolicy? = null): MarketWarning? {
        if(result.availability != Availability.AVAILABLE || result.source == MarketSource.PROVISIONAL) return null
        val reference = result.median ?: return null
        if(reference <= BigDecimal.ZERO) return null
        val above = ((required - reference) * BigDecimal(100)).divide(reference, MathContext.DECIMAL128)
        return if(above > (policy?.warningPercent ?: result.warningPercent)) MarketWarning(above, required, reference, "Tu meta podría ser difícil de alcanzar bajo estos supuestos; superar una referencia no la hace imposible.") else null
    }
}
