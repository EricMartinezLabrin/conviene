@file:kotlinx.serialization.UseSerializers(com.fadetechs.conviene.core.DecimalSerializer::class)
package com.fadetechs.conviene.server

import com.fadetechs.conviene.core.*
import java.math.BigDecimal
import java.math.MathContext
import kotlinx.serialization.Serializable

@Serializable data class AggregateValue(
    val valid: Long = 0, val excluded: Long = 0,
    val sumRatios: BigDecimal = BigDecimal.ZERO, val sumFares: BigDecimal = BigDecimal.ZERO,
    val denominator: BigDecimal = BigDecimal.ZERO,
    val histogram: RatioHistogram = RatioHistogram(), val contributors: ContributorSketch = ContributorSketch(),
    val updatedAt:Long=0, val days:Set<String> = emptySet(),val regions:Set<String> = emptySet(),
    val minimum:BigDecimal?=null,val maximum:BigDecimal?=null
) {
    fun add(offer: MarketOffer, contributor: String, metric: MarketMetric,histogramWeight:Long=1): AggregateValue {
        val ratio = offer.ratio(metric)
        if(ratio == null || !ratio.toDouble().isFinite() || ratio.toDouble() !in 1e-20..1e20 || offer.fareBasis == FareBasis.UNKNOWN) return copy(excluded = excluded + 1)
        val denominator = when(metric) {
            MarketMetric.OFFER_PER_KM -> BigDecimal.valueOf(offer.kilometres!!)
            MarketMetric.OFFER_PER_HOUR -> BigDecimal.valueOf(offer.minutes!!).divide(BigDecimal(60), MathContext.DECIMAL128)
            else -> return copy(excluded = excluded + 1)
        }
        return copy(valid = valid + 1, sumRatios = sumRatios + ratio, sumFares = sumFares + offer.fare,
            denominator = this.denominator + denominator, histogram = histogram.add(ratio,histogramWeight), contributors = contributors.add(contributor),
            minimum=minimum?.min(ratio) ?: ratio,maximum=maximum?.max(ratio) ?: ratio)
    }
    fun merge(other: AggregateValue) = AggregateValue(valid + other.valid, excluded + other.excluded,
        sumRatios + other.sumRatios, sumFares + other.sumFares, denominator + other.denominator,
        histogram.merge(other.histogram), contributors.merge(other.contributors),maxOf(updatedAt,other.updatedAt),days+other.days,regions+other.regions,
        listOfNotNull(minimum,other.minimum).minOrNull(),listOfNotNull(maximum,other.maximum).maxOrNull())
}
