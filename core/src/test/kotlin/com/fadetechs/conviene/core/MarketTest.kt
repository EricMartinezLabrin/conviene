package com.fadetechs.conviene.core
import kotlin.test.*

class MarketTest {
    @Test fun normalizedMixturePreservesMassAndCannotCreatePhantomBins() {
        val distribution=RatioHistogram(mapOf(1 to 1L,2 to 200L,3 to 999L))
        for(total in listOf(1L,7L,100000L)) {
            val scaled=distribution.rescale(total)
            assertEquals(total,scaled.bins.values.sum())
            assertTrue(scaled.bins.keys.all {it in distribution.bins})
            scaled.bins.forEach {(bin,count)->assertTrue(kotlin.math.abs(count-distribution.bins.getValue(bin)*total/1200.0)<1.0)}
        }
        assertTrue(distribution.rescale(0).bins.isEmpty())
    }
    @Test fun mergingHistogramsPreservesDistributionAndBounds() {
        val data = (1..1000).map { decimal(it.toString()) }
        val direct = data.fold(RatioHistogram()) { a,v -> a.add(v) }
        val merged = data.chunked(70).map { values -> values.fold(RatioHistogram()) { a,v -> a.add(v) } }.fold(RatioHistogram(), RatioHistogram::merge)
        assertEquals(direct, merged)
        for(p in listOf(10,50,90,99)) {
            val (lower, upper) = merged.percentile(p)!!
            val exact = decimal((p*10).toString())
            assertTrue(exact >= lower && exact <= upper)
            assertTrue(upper.toDouble() / lower.toDouble() <= 1.01000001)
        }
        assertNull(RatioHistogram().percentile(50))
    }
    @Test fun provisionalAndInsufficientDataNeverDeclareGoalsUnrealistic() {
        val filter = AnalyticsFilter(Country.MX, Platform.UBER, MarketMetric.OFFER_PER_HOUR, 0, 100)
        val reference = AnalyticsResult(filter, Availability.AVAILABLE, MarketSource.EXTERNAL_NATIONAL, median = decimal("140"))
        assertNotNull(MarketRecommendations.warning(decimal("181.33"), reference))
        assertNull(MarketRecommendations.warning(decimal("181.33"), reference.copy(source = MarketSource.PROVISIONAL)))
        assertNull(MarketRecommendations.warning(decimal("181.33"), reference.copy(availability = Availability.INSUFFICIENT)))
        assertFailsWith<IllegalArgumentException> { filter.copy(country = Country.CL, platform = Platform.DIDI).validate() }
        assertFailsWith<IllegalArgumentException>{filter.copy(from=Long.MIN_VALUE,until=Long.MAX_VALUE).validate()}
    }
}
