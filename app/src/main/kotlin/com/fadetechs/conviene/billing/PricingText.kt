package com.fadetechs.conviene.billing

/** Play returns ISO-8601 periods (P7D, P1M, P1Y); show buyers plain terms before they confirm. */
internal data class PricePhase(val formattedPrice: String, val billingPeriod: String, val priceAmountMicros: Long)

private val isoPeriod = Regex("^P(\\d+)([DWMY])$")

internal fun billingPeriodLabel(period: String): String {
    val match = isoPeriod.matchEntire(period) ?: return period
    val count = match.groupValues[1].toInt()
    val (one, many) = when (match.groupValues[2]) {
        "D" -> "día" to "días"
        "W" -> "semana" to "semanas"
        "M" -> "mes" to "meses"
        else -> "año" to "años"
    }
    return if (count == 1) one else "$count $many"
}

internal fun describePricing(phases: List<PricePhase>): String = phases.joinToString(", luego ") { phase ->
    val period = billingPeriodLabel(phase.billingPeriod)
    val span = if (isoPeriod.matchEntire(phase.billingPeriod)?.groupValues?.get(1) == "1") "1 $period" else period
    if (phase.priceAmountMicros == 0L) "Gratis durante $span" else "${phase.formattedPrice} cada $period"
}
