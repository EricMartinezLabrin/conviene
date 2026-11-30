package com.fadetechs.conviene.core

import java.math.BigDecimal
import java.math.MathContext

object Profitability {
    fun evaluate(offer: Offer, config: DriverConfig): Evaluation {
        config.validate()
        val km = offer.totalKm
        val min = offer.totalMinutes
        if (offer.country != config.country || offer.fare <= BigDecimal.ZERO ||
            km == null || min == null || !km.isFinite() || !min.isFinite() || km <= 0 || min <= 0 ||
            listOfNotNull(offer.pickupKm, offer.tripKm, offer.pickupMinutes, offer.tripMinutes).any { !it.isFinite() || it < 0 })
            return Evaluation(offer, config, Level.UNKNOWN, ratedOnOfferedPayment = true)
        val income = offer.fare * (BigDecimal.ONE - (config.commissions[offer.platform] ?: BigDecimal.ZERO))
        val distance = BigDecimal.valueOf(km)
        val energy = distance.divide(BigDecimal.valueOf(config.efficiency), MathContext.DECIMAL128) * config.energyPrice
        val maintenance = distance * config.maintenancePerKm
        val net = income - energy - maintenance
        val perKm = net.divide(distance, MathContext.DECIMAL128)
        val perHour = net.multiply(BigDecimal(60)).divide(BigDecimal.valueOf(min), MathContext.DECIMAL128)
        val offeredKm = offer.fare.divide(distance, MathContext.DECIMAL128)
        val offeredHour = offer.fare.multiply(BigDecimal(60)).divide(BigDecimal.valueOf(min), MathContext.DECIMAL128)
        val level = when {
            offeredKm >= config.greenKm && offeredHour >= config.greenHour && offer.pickupKm!! <= config.maxPickupKm -> Level.HIGH
            offeredKm >= config.yellowKm && offeredHour >= config.yellowHour -> Level.MEDIUM
            else -> Level.LOW
        }
        return Evaluation(offer, config, level, income, energy, maintenance, net, perKm, perHour, ratedOnOfferedPayment = true)
    }
}

data class FinancialSummary(
    val income: BigDecimal, val estimatedCosts: BigDecimal, val expenses: BigDecimal,
    val estimatedNet: BigDecimal, val cashNet: BigDecimal, val totalKm: Double,
    val totalMinutes: Double, val completedTrips: Int
) {
    val perKm get() = if (totalKm > 0) estimatedNet.divide(BigDecimal.valueOf(totalKm), MathContext.DECIMAL128) else null
    val perHour get() = if (totalMinutes > 0) estimatedNet.multiply(BigDecimal(60)).divide(BigDecimal.valueOf(totalMinutes), MathContext.DECIMAL128) else null
}
object Finance {
    fun summarize(trips: List<Trip>, expenses: List<Expense>, extras: List<ExtraIncome>): FinancialSummary {
        val completed = trips.filter { it.status == TripStatus.COMPLETED && !it.evaluation.offer.simulated }
        val income = completed.fold(BigDecimal.ZERO) { acc, t -> acc + (t.finalIncome ?: BigDecimal.ZERO) } + extras.fold(BigDecimal.ZERO) { a, e -> a + e.amount }
        val costs = completed.fold(BigDecimal.ZERO) { acc, t -> acc + (t.evaluation.energyCost ?: BigDecimal.ZERO) + (t.evaluation.maintenanceCost ?: BigDecimal.ZERO) }
        val spent = expenses.fold(BigDecimal.ZERO) { a, e -> a + e.amount }
        return FinancialSummary(income, costs, spent, income - costs, income - spent,
            completed.sumOf { it.evaluation.offer.totalKm ?: 0.0 }, completed.sumOf { it.evaluation.offer.totalMinutes ?: 0.0 }, completed.size)
    }
}

