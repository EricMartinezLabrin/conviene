package com.fadetechs.conviene.core

import java.math.BigDecimal
import java.math.MathContext

object Profitability {
    fun evaluate(offer: Offer, config: DriverConfig): Evaluation {
        config.validate()
        if(offer.country != config.country || offer.fare <= BigDecimal.ZERO) return Evaluation(offer, config, Level.UNKNOWN, ratedOnOfferedPayment = true)
        val km = offer.totalKm
        val min = offer.totalMinutes
        val distanceOnly = offer.platform == Platform.INDRIVE && min == null
        val reasons = if(offer.platform == Platform.INDRIVE) buildList {
            if(offer.paymentMethod != PaymentMethod.UNKNOWN && offer.paymentMethod !in config.inDrivePayments) add(EvaluationReason.PAYMENT_MISMATCH)
            if(offer.serviceType != ServiceType.UNKNOWN && offer.serviceType !in config.inDriveServices) add(EvaluationReason.SERVICE_MISMATCH)
            if(offer.paymentMethod == PaymentMethod.UNKNOWN && config.inDrivePayments != PaymentMethod.known) add(EvaluationReason.PAYMENT_UNKNOWN)
            if(offer.serviceType == ServiceType.UNKNOWN && config.inDriveServices != ServiceType.known) add(EvaluationReason.SERVICE_UNKNOWN)
        } else emptyList()
        val rejected = reasons.any { it == EvaluationReason.PAYMENT_MISMATCH || it == EvaluationReason.SERVICE_MISMATCH }
        if (km == null || !km.isFinite() || km <= 0 || (!distanceOnly && (min == null || !min.isFinite() || min <= 0)) ||
            listOfNotNull(offer.pickupKm, offer.tripKm, offer.pickupMinutes, offer.tripMinutes).any { !it.isFinite() || it < 0 })
            return Evaluation(offer, config, if(rejected) Level.LOW else Level.UNKNOWN, ratedOnOfferedPayment = true, reasons = reasons)
        val income = offer.fare * (BigDecimal.ONE - FinancialPlanning.commission(config, offer.platform))
        val distance = BigDecimal.valueOf(km)
        val energy = if (config.efficiency > 0 && config.energyPrice > BigDecimal.ZERO)
            distance.divide(BigDecimal.valueOf(config.efficiency), MathContext.DECIMAL128) * config.energyPrice else null
        val maintenance = distance * config.maintenancePerKm
        val other = distance * config.planning.otherPerKm
        val net = energy?.let { income - it - maintenance - other }
        val perKm = net?.divide(distance, MathContext.DECIMAL128)
        val perHour = min?.let { minutes -> net?.multiply(BigDecimal(60))?.divide(BigDecimal.valueOf(minutes), MathContext.DECIMAL128) }
        val offeredKm = offer.fare.divide(distance, MathContext.DECIMAL128)
        val offeredHour = min?.let { offer.fare.multiply(BigDecimal(60)).divide(BigDecimal.valueOf(it), MathContext.DECIMAL128) }
        val level = when {
            rejected -> Level.LOW
            reasons.isNotEmpty() -> Level.UNKNOWN
            offeredKm >= config.greenKm && (distanceOnly || offeredHour!! >= config.greenHour) && offer.pickupKm!! <= config.maxPickupKm -> Level.HIGH
            offeredKm >= config.yellowKm && (distanceOnly || offeredHour!! >= config.yellowHour) -> Level.MEDIUM
            else -> Level.LOW
        }
        return Evaluation(offer, config, level, income, energy, maintenance, net, perKm, perHour, ratedOnOfferedPayment = true, reasons = reasons, otherOperatingCost = other)
    }
}

data class FinancialSummary(
    val income: BigDecimal, val estimatedCosts: BigDecimal?, val expenses: BigDecimal,
    val estimatedNet: BigDecimal?, val cashNet: BigDecimal, val totalKm: Double,
    val totalMinutes: Double, val completedTrips: Int, val completeDurations: Boolean = true, val pendingIncomeTrips: Int = 0
) {
    val perKm get() = if (pendingIncomeTrips == 0 && totalKm > 0) estimatedNet?.divide(BigDecimal.valueOf(totalKm), MathContext.DECIMAL128) else null
    val perHour get() = if (pendingIncomeTrips == 0 && completeDurations && totalMinutes > 0) estimatedNet?.multiply(BigDecimal(60))?.divide(BigDecimal.valueOf(totalMinutes), MathContext.DECIMAL128) else null
}
object Finance {
    fun summarize(trips: List<Trip>, expenses: List<Expense>, extras: List<ExtraIncome>): FinancialSummary {
        val completed = trips.filter { it.status == TripStatus.COMPLETED && !it.evaluation.offer.simulated }
        val priced = completed.filter { it.incomeConfirmed }
        val income = priced.fold(BigDecimal.ZERO) { acc, t -> acc + t.recordedIncome!! } + extras.fold(BigDecimal.ZERO) { a, e -> a + e.amount }
        val costs = if (priced.any { it.evaluation.energyCost == null || it.evaluation.maintenanceCost == null }) null
            else priced.fold(BigDecimal.ZERO) { acc, t -> acc + t.evaluation.energyCost!! + t.evaluation.maintenanceCost!! + t.evaluation.otherOperatingCost }
        val spent = expenses.fold(BigDecimal.ZERO) { a, e -> a + e.amount }
        return FinancialSummary(income, costs, spent, costs?.let { income - it }, income - spent,
            completed.sumOf { it.evaluation.offer.totalKm ?: 0.0 }, completed.sumOf { it.evaluation.offer.totalMinutes ?: 0.0 }, completed.size,
            completed.all { it.evaluation.offer.totalMinutes != null }, completed.size - priced.size)
    }
}

