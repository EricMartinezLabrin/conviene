package com.fadetechs.conviene.billing

/** How Play applies a pricing phase (ProductDetails.RecurrenceMode). */
internal enum class Recurrence { INFINITE, FINITE, ONCE, UNKNOWN }

/**
 * One Play pricing phase, keeping what buyers must see before confirming: price, ISO-8601 period (P7D, P1M, P1Y),
 * how many billing cycles it lasts and whether it recurs.
 */
internal data class PricePhase(val formattedPrice: String, val billingPeriod: String, val priceAmountMicros: Long,
    val billingCycleCount: Int, val recurrence: Recurrence, val currencyCode: String = "")

internal fun offersSevenDayTrial(phases: List<PricePhase>): Boolean = phases.firstOrNull()?.let {
    it.priceAmountMicros==0L && it.recurrence in setOf(Recurrence.FINITE,Recurrence.ONCE) &&
        it.billingPeriod in setOf("P7D","P1W") && (it.recurrence==Recurrence.ONCE || it.billingCycleCount==1)
} == true

internal fun showTrialBanner(history: com.fadetechs.conviene.core.PremiumHistory?, active: Boolean, eligibleOffer: Boolean): Boolean =
    history?.complete==true && !history.everPremium && !active && eligibleOffer

/** Compare ordinary renewal prices, never free trials or introductory discounts. */
internal fun annualSavingsPercent(monthly: List<PricePhase>, annual: List<PricePhase>): Int? {
    val month = monthly.lastOrNull { it.recurrence == Recurrence.INFINITE && it.billingPeriod == "P1M" } ?: return null
    val year = annual.lastOrNull { it.recurrence == Recurrence.INFINITE && it.billingPeriod == "P1Y" } ?: return null
    if(month.currencyCode.isBlank() || month.currencyCode != year.currencyCode || month.priceAmountMicros <= 0 || year.priceAmountMicros <= 0) return null
    val twelveMonths = month.priceAmountMicros.toBigDecimal().multiply(java.math.BigDecimal(12))
    val saving = twelveMonths.subtract(year.priceAmountMicros.toBigDecimal())
    if(saving.signum() <= 0) return null
    return saving.multiply(java.math.BigDecimal(100)).divide(twelveMonths,0,java.math.RoundingMode.DOWN).intValueExact().takeIf { it>0 }
}

private val isoPeriod = Regex("^P(\\d+)([DWMY])$")
private val units = mapOf("D" to ("día" to "días"), "W" to ("semana" to "semanas"), "M" to ("mes" to "meses"), "Y" to ("año" to "años"))

private fun span(count: Int, unit: String): String = units.getValue(unit).let { (one, many) -> if (count == 1) "1 $one" else "$count $many" }

/** «mes», «3 meses», «7 días»: the period between charges. Unknown formats are shown unchanged rather than guessed. */
internal fun billingPeriodLabel(period: String): String {
    val match = isoPeriod.matchEntire(period) ?: return period
    val count = match.groupValues[1].toInt()
    return if (count == 1) units.getValue(match.groupValues[2]).first else span(count, match.groupValues[2])
}

/** Total time covered by [cycles] periods: P1M × 3 → «3 meses», P7D × 1 → «7 días». */
private fun duration(period: String, cycles: Int): String {
    val match = isoPeriod.matchEntire(period) ?: return if (cycles <= 1) period else "$cycles × $period"
    return span(match.groupValues[1].toInt() * cycles.coerceAtLeast(1), match.groupValues[2])
}

private fun describe(phase: PricePhase): String {
    val free = phase.priceAmountMicros == 0L
    return when (phase.recurrence) {
        Recurrence.INFINITE -> if (free) "Gratis" else "${phase.formattedPrice} cada ${billingPeriodLabel(phase.billingPeriod)}"
        Recurrence.FINITE -> {
            val total = duration(phase.billingPeriod, phase.billingCycleCount)
            if (free) "Gratis durante $total"
            else if (phase.billingCycleCount <= 1) "${phase.formattedPrice} por $total"
            else "${phase.formattedPrice} cada ${billingPeriodLabel(phase.billingPeriod)} durante $total"
        }
        Recurrence.ONCE -> if (free) "Gratis durante ${duration(phase.billingPeriod, 1)}"
            else "Pago único de ${phase.formattedPrice} por ${duration(phase.billingPeriod, 1)}"
        Recurrence.UNKNOWN -> "${phase.formattedPrice} por ${duration(phase.billingPeriod, 1)} (condiciones según Google Play)"
    }
}

/** Price schedule in order, e.g. «MXN 49.00 cada mes durante 3 meses, luego MXN 99.00 cada mes». */
internal fun describePricing(phases: List<PricePhase>): String = phases.joinToString(", luego ", transform = ::describe)

/** Renewal statement for the confirmation dialog, derived from the same phases. */
internal fun renewalTerms(phases: List<PricePhase>): String = when (phases.lastOrNull()?.recurrence) {
    Recurrence.INFINITE -> "Se renueva automáticamente con el último precio indicado hasta que canceles en Google Play. " +
        "Puedes cancelar antes de cada renovación."
    Recurrence.FINITE, Recurrence.ONCE -> "No se renueva automáticamente: el acceso termina al acabar el periodo indicado."
    else -> "Revisa en Google Play las condiciones de renovación antes de confirmar."
}
