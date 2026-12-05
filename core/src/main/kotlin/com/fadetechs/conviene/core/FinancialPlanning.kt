@file:kotlinx.serialization.UseSerializers(DecimalSerializer::class)
package com.fadetechs.conviene.core

import java.math.BigDecimal
import java.math.MathContext
import kotlinx.serialization.Serializable

private val precision = MathContext.DECIMAL128
@Serializable enum class FareBasis { UNKNOWN, DRIVER_PAYMENT, GROSS_BEFORE_COMMISSION }
@Serializable data class PlanningInputs(
    val hours: BigDecimal = BigDecimal.ZERO,
    val kilometres: BigDecimal = BigDecimal.ZERO,
    val otherPerKm: BigDecimal = BigDecimal.ZERO,
    val fixedDaily: BigDecimal = BigDecimal.ZERO
)
@Serializable data class SignalThresholds(val greenKm: BigDecimal, val greenHour: BigDecimal, val yellowKm: BigDecimal, val yellowHour: BigDecimal) {
    fun applyTo(config: DriverConfig) = config.copy(greenKm = greenKm, greenHour = greenHour, yellowKm = yellowKm, yellowHour = yellowHour)
    companion object { fun from(config: DriverConfig) = SignalThresholds(config.greenKm, config.greenHour, config.yellowKm, config.yellowHour) }
}
@Serializable data class FinancialRecommendation(
    val platform: Platform, val energyPerKm: BigDecimal, val operatingPerKm: BigDecimal,
    val dailyCosts: BigDecimal, val greenRevenue: BigDecimal, val yellowRevenue: BigDecimal,
    val thresholds: SignalThresholds
)
data class CostGuidance(
    val energyPerKm: BigDecimal,
    val operatingPerKm: BigDecimal,
    val netGoalPerHour: BigDecimal
)
@Serializable data class WorkAlternative(
    val operatingPerHour: BigDecimal, val netPerHour: BigDecimal, val netForShift: BigDecimal,
    val requiredHours: BigDecimal?, val additionalHours: BigDecimal?, val goalReduction: BigDecimal,
    val assumption: String
)
object FinancialPlanning {
    /** Costs and net goal only; no assumed shift distance or automatic fare thresholds. */
    fun costGuidance(config: DriverConfig): CostGuidance {
        bounded(config.energyPrice, config.maintenancePerKm, config.planning.otherPerKm,
            config.planning.fixedDaily, config.dailyGoal, config.planning.hours)
        require(config.efficiency.isFinite() && config.efficiency > 0 && config.energyPrice > BigDecimal.ZERO) {
            "Completa el rendimiento y el precio de energía"
        }
        require(config.dailyGoal > BigDecimal.ZERO && config.planning.hours > BigDecimal.ZERO && config.planning.hours <= BigDecimal(24)) {
            "Completa tu meta y las horas de trabajo (mayores que cero y hasta 24)"
        }
        require(config.maintenancePerKm >= BigDecimal.ZERO && config.planning.otherPerKm >= BigDecimal.ZERO && config.planning.fixedDaily >= BigDecimal.ZERO) {
            "Los gastos no pueden ser negativos"
        }
        val energy = config.energyPrice.divide(BigDecimal.valueOf(config.efficiency), precision)
        return CostGuidance(energy, energy + config.maintenancePerKm + config.planning.otherPerKm,
            config.dailyGoal.divide(config.planning.hours, precision))
    }
    private fun bounded(vararg values:BigDecimal) {
        require(values.all {it.scale() in -100..100 && it.abs()<=decimal("1000000000000")}) {"Usa cantidades dentro del rango permitido"}
    }
    fun maintenance(servicePrice: BigDecimal, kilometres: BigDecimal): BigDecimal {
        bounded(servicePrice,kilometres)
        require(servicePrice >= BigDecimal.ZERO && kilometres > BigDecimal.ZERO) { "El servicio no puede ser negativo y los kilómetros deben ser mayores que cero" }
        return servicePrice.divide(kilometres, precision)
    }
    fun dailyKilometres(referenceKm: BigDecimal, referenceHours: BigDecimal, hours: BigDecimal): BigDecimal {
        bounded(referenceKm,referenceHours,hours)
        require(referenceKm > BigDecimal.ZERO && referenceHours > BigDecimal.ZERO && hours > BigDecimal.ZERO) { "Indica kilómetros y horas mayores que cero" }
        return referenceKm.multiply(hours).divide(referenceHours, precision)
    }
    fun commission(config: DriverConfig, platform: Platform): BigDecimal =
        if(config.fareBases[platform] == FareBasis.DRIVER_PAYMENT) BigDecimal.ZERO else config.commissions[platform] ?: BigDecimal.ZERO

    fun recommend(config: DriverConfig, platform: Platform): FinancialRecommendation {
        bounded(config.energyPrice,config.dailyGoal,config.maintenancePerKm,config.planning.hours,config.planning.kilometres,config.planning.otherPerKm,config.planning.fixedDaily,config.commissions[platform] ?: BigDecimal.ZERO)
        require(config.country!=Country.CL || platform!=Platform.DIDI) {"DiDi no está habilitado en Chile"}
        val p = config.planning
        require(config.efficiency.isFinite() && config.efficiency > 0 && config.energyPrice > BigDecimal.ZERO) { "Completa el rendimiento y el precio de energía" }
        require(config.dailyGoal > BigDecimal.ZERO && p.hours > BigDecimal.ZERO && p.hours <= BigDecimal(24) && p.kilometres > BigDecimal.ZERO) { "Completa tu meta, horas (hasta 24) y kilómetros diarios" }
        require(config.maintenancePerKm >= BigDecimal.ZERO && p.otherPerKm >= BigDecimal.ZERO && p.fixedDaily >= BigDecimal.ZERO) { "Los gastos no pueden ser negativos" }
        val commission = commission(config, platform)
        require(commission >= BigDecimal.ZERO && commission < BigDecimal.ONE) { "La comisión debe estar entre 0 y menos del 100%" }
        val energy = config.energyPrice.divide(BigDecimal.valueOf(config.efficiency), precision)
        val operating = energy + config.maintenancePerKm + p.otherPerKm
        val costs = p.kilometres * operating + p.fixedDaily
        val retained = BigDecimal.ONE - commission
        val green = (config.dailyGoal + costs).divide(retained, precision)
        val yellow = (config.dailyGoal * decimal("0.80") + costs).divide(retained, precision)
        return FinancialRecommendation(platform, energy, operating, costs, green, yellow,
            SignalThresholds(green.divide(p.kilometres, precision), green.divide(p.hours, precision), yellow.divide(p.kilometres, precision), yellow.divide(p.hours, precision)))
    }
    /** This input is revenue per entire working hour, never an individual offer's hourly ratio. */
    fun alternative(config: DriverConfig, platform: Platform, shiftRevenuePerHour: BigDecimal, kilometresPerWorkingHour: BigDecimal): WorkAlternative {
        bounded(shiftRevenuePerHour,kilometresPerWorkingHour)
        require(shiftRevenuePerHour >= BigDecimal.ZERO && kilometresPerWorkingHour >= BigDecimal.ZERO) { "Las referencias no pueden ser negativas" }
        val recommendation = recommend(config, platform)
        val variable = recommendation.operatingPerKm * kilometresPerWorkingHour
        val marginal = shiftRevenuePerHour * (BigDecimal.ONE - commission(config, platform)) - variable
        val earned = marginal * config.planning.hours - config.planning.fixedDaily
        val required = if(marginal > BigDecimal.ZERO) (config.dailyGoal + config.planning.fixedDaily).divide(marginal, precision) else null
        return WorkAlternative(variable, marginal, earned, required,
            required?.let { (it - config.planning.hours).max(BigDecimal.ZERO) }, (config.dailyGoal - earned).max(BigDecimal.ZERO),
            "Supone facturación y kilómetros constantes por hora de jornada, incluyendo espera y recorridos vacíos; no garantiza ingresos.")
    }
}
