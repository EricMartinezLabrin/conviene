package com.fadetechs.conviene.core

import java.math.BigDecimal
import kotlin.math.*
import kotlinx.serialization.Serializable

/** Positive ratios only. A bin's upper/lower ratio is 1.01; merging adds counts, never percentiles. */
@Serializable data class RatioHistogram(val bins: Map<Int, Long> = emptyMap()) {
    fun add(value: BigDecimal,weight:Long=1): RatioHistogram {
        require(value.signum() > 0 && value.toDouble().isFinite())
        require(weight>0)
        val bin = floor(ln(value.toDouble()) / ln(1.01)).toInt()
        require(bin in -5000..5000)
        return copy(bins = bins + (bin to Math.addExact(bins[bin] ?: 0L, weight)))
    }
    fun merge(other: RatioHistogram): RatioHistogram {
        val merged = bins.toMutableMap()
        other.bins.forEach { (key, count) -> require(count >= 0); merged[key] = Math.addExact(merged[key] ?: 0L, count) }
        return copy(bins = merged)
    }
    /** Largest-remainder apportionment preserves total mass with <1 count rounding error per bin. */
    fun rescale(total:Long):RatioHistogram {
        require(total>=0)
        if(total==0L || bins.isEmpty())return RatioHistogram()
        val mass=bins.values.fold(0L,Math::addExact).toBigInteger()
        require(mass.signum()>0)
        val parts=bins.map {(bin,count)->val qr=(count.toBigInteger()*total.toBigInteger()).divideAndRemainder(mass);Triple(bin,qr[0].longValueExact(),qr[1])}
        val remainder=total-parts.sumOf {it.second}
        val extra=parts.sortedWith(compareByDescending<Triple<Int,Long,java.math.BigInteger>>{it.third}.thenBy{it.first}).take(remainder.toInt()).map {it.first}.toSet()
        return RatioHistogram(parts.associate {it.first to it.second+(if(it.first in extra)1 else 0)}.filterValues {it>0})
    }
    fun percentile(percentile: Int): Pair<BigDecimal, BigDecimal>? {
        require(percentile in 1..99)
        val count = bins.values.sum()
        if(count == 0L) return null
        val rank = ceil(count * percentile / 100.0).toLong().coerceAtLeast(1)
        var seen = 0L
        val bin = bins.toSortedMap().entries.first { seen += it.value; seen >= rank }.key
        return BigDecimal.valueOf(1.01.pow(bin)) to BigDecimal.valueOf(1.01.pow(bin + 1))
    }
}
