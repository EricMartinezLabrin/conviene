@file:kotlinx.serialization.UseSerializers(DecimalSerializer::class)
package com.fadetechs.conviene.core

import java.math.BigDecimal
import java.math.RoundingMode
import kotlinx.serialization.*
import kotlinx.serialization.descriptors.*
import kotlinx.serialization.encoding.*

object DecimalSerializer : KSerializer<BigDecimal> {
    override val descriptor = PrimitiveSerialDescriptor("Decimal", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: BigDecimal) = encoder.encodeString(value.toPlainString())
    override fun deserialize(decoder: Decoder) = decoder.decodeString().toBigDecimal()
}
fun decimal(value: String) = value.toBigDecimal()
fun BigDecimal.money(country: Country) = setScale(country.decimals, RoundingMode.HALF_UP)
@Serializable enum class Country(val currency: String, val decimals: Int) { MX("MXN", 2), CL("CLP", 0) }
@Serializable enum class Platform(val packageName: String, val label: String) {
    UBER("com.ubercab.driver", "Uber"), DIDI("com.didiglobal.driver", "DiDi"), INDRIVE("sinet.startup.inDriver", "inDrive");
    companion object { fun fromPackage(value: String) = entries.firstOrNull { it.packageName == value } }
}
@Serializable enum class Energy { GASOLINE, PREMIUM, DIESEL, GAS, ELECTRIC }
@Serializable enum class PaymentMethod(val label: String) {
    CASH("Efectivo"), CARD("Tarjeta"), SPEI("SPEI"), UNKNOWN("Pago no identificado");
    companion object { val known get() = entries.filterNot { it == UNKNOWN }.toSet() }
}
@Serializable enum class ServiceType(val label: String) {
    RIDE("Viaje"), RIDE_PLUS("Viaje+"), DELIVERY("Repartidor"), UNKNOWN("Servicio no identificado");
    companion object { val known get() = entries.filterNot { it == UNKNOWN }.toSet() }
}
@Serializable enum class EvaluationReason(val description: String) {
    PAYMENT_MISMATCH("Forma de pago no aceptada"), SERVICE_MISMATCH("Tipo de servicio no aceptado"),
    PAYMENT_UNKNOWN("Forma de pago no identificada"), SERVICE_UNKNOWN("Tipo de servicio no identificado")
}
@Serializable data class DriverConfig(
    val country: Country = Country.MX,
    val energy: Energy = Energy.GASOLINE,
    val energyPrice: BigDecimal = BigDecimal.ZERO,
    val efficiency: Double = 0.0,
    val maintenancePerKm: BigDecimal = BigDecimal.ZERO,
    val greenKm: BigDecimal = BigDecimal.ZERO,
    val greenHour: BigDecimal = BigDecimal.ZERO,
    val yellowKm: BigDecimal = BigDecimal.ZERO,
    val yellowHour: BigDecimal = BigDecimal.ZERO,
    val maxPickupKm: Double = 3.5,
    val dailyGoal: BigDecimal = BigDecimal.ZERO,
    val commissions: Map<Platform, BigDecimal> = emptyMap(),
    val enabled: Set<Platform> = setOf(Platform.UBER, Platform.DIDI, Platform.INDRIVE),
    val overlaySeconds: Int = 12,
    val overlayX: Int = 0,
    val overlayY: Int = 180,
    val configured: Boolean = false,
    val inDrivePayments: Set<PaymentMethod> = PaymentMethod.known,
    val inDriveServices: Set<ServiceType> = ServiceType.known,
    val planning: PlanningInputs = PlanningInputs(),
    val fareBases: Map<Platform, FareBasis> = emptyMap(),
    val vehicleType: String = "AUTO"
) {
    fun validate() {
        require(efficiency.isFinite() && efficiency >= 0) { "El rendimiento no puede ser negativo" }
        require(energyPrice >= BigDecimal.ZERO) { "El precio de energía no puede ser negativo" }
        require(maintenancePerKm >= BigDecimal.ZERO) { "El mantenimiento no puede ser negativo" }
        require(planning.otherPerKm >= BigDecimal.ZERO && planning.fixedDaily >= BigDecimal.ZERO) { "Los gastos adicionales no pueden ser negativos" }
        require(planning.hours>=BigDecimal.ZERO && planning.hours<=BigDecimal(24) && planning.kilometres>=BigDecimal.ZERO){"Revisa las horas (0 a 24) y los kilómetros de la jornada"}
        require(yellowKm > BigDecimal.ZERO && yellowHour >= BigDecimal.ZERO &&
            (enabled.none { it != Platform.INDRIVE } || yellowHour > BigDecimal.ZERO)) { "Define los mínimos amarillos; el mínimo por hora no aplica si usas solo inDrive" }
        require(greenKm >= yellowKm && greenHour >= yellowHour) { "Los mínimos verdes deben ser mayores o iguales a los amarillos" }
        require(maxPickupKm.isFinite() && maxPickupKm >= 0 && dailyGoal >= BigDecimal.ZERO) { "Revisa recogida y meta diaria" }
        require(commissions.values.all { it >= BigDecimal.ZERO && it < BigDecimal.ONE }) { "Comisión entre 0 y menos de 100%" }
        require(overlaySeconds in 3..60) { "Duración entre 3 y 60 segundos" }
        require(enabled.isNotEmpty() && (country != Country.CL || Platform.DIDI !in enabled)) { "Selecciona plataformas válidas para el país" }
        if(Platform.INDRIVE in enabled) {
            require(inDrivePayments.isNotEmpty() && inDrivePayments.all { it in PaymentMethod.known }) { "Selecciona al menos una forma de pago de inDrive" }
            require(inDriveServices.isNotEmpty() && inDriveServices.all { it in ServiceType.known }) { "Selecciona al menos un tipo de servicio de inDrive" }
        }
    }
}
@Serializable data class Offer(
    val id: String = java.util.UUID.randomUUID().toString(),
    val platform: Platform, val country: Country, val fare: BigDecimal,
    val pickupKm: Double?, val tripKm: Double?, val pickupMinutes: Double?, val tripMinutes: Double?,
    val timestamp: Long = System.currentTimeMillis(), val simulated: Boolean = false,
    val paymentMethod: PaymentMethod = PaymentMethod.UNKNOWN, val serviceType: ServiceType = ServiceType.UNKNOWN
) {
    val totalKm get() = if (pickupKm != null && tripKm != null) pickupKm + tripKm else null
    val totalMinutes get() = if (pickupMinutes != null && tripMinutes != null) pickupMinutes + tripMinutes else null
    val signature get() = "$platform|$country|$fare|$pickupKm|$tripKm|$pickupMinutes|$tripMinutes|$paymentMethod|$serviceType"
}
@Serializable enum class Level { HIGH, MEDIUM, LOW, UNKNOWN }
@Serializable data class Evaluation(
    val offer: Offer, val config: DriverConfig, val level: Level,
    val income: BigDecimal? = null, val energyCost: BigDecimal? = null,
    val maintenanceCost: BigDecimal? = null, val net: BigDecimal? = null,
    val perKm: BigDecimal? = null, val perHour: BigDecimal? = null,
    val ratedOnOfferedPayment: Boolean = false,
    val reasons: List<EvaluationReason> = emptyList(),
    val otherOperatingCost: BigDecimal = BigDecimal.ZERO
) {
    val distanceOnly get() = offer.platform == Platform.INDRIVE && offer.totalMinutes == null
    // Preserve stored net metrics for accounting and historical records.
    val offeredPerKm get() = offer.totalKm?.takeIf { it.isFinite() && it > 0 }?.let {
        offer.fare.divide(BigDecimal.valueOf(it), java.math.MathContext.DECIMAL128)
    }
    val offeredPerHour get() = offer.totalMinutes?.takeIf { it.isFinite() && it > 0 }?.let {
        offer.fare.multiply(BigDecimal(60)).divide(BigDecimal.valueOf(it), java.math.MathContext.DECIMAL128)
    }
}
@Serializable enum class TripStatus { PENDING, ACTIVE, COMPLETED, CANCELLED }
@Serializable data class Trip(
    val id: String = java.util.UUID.randomUUID().toString(), val evaluation: Evaluation,
    val status: TripStatus = TripStatus.PENDING, val finalIncome: BigDecimal? = null,
    val startedAt: Long? = null, val finishedAt: Long? = null, val shiftId: String? = null,
    val notes: String = "", val automaticTracking: AutomaticTripTracking? = null
) {
    /** The accepted offer is the account amount for automatic trips, including older records. */
    val recordedIncome get() = if(automaticTracking != null) evaluation.offer.fare else finalIncome
    val incomeConfirmed get() = status == TripStatus.COMPLETED && recordedIncome?.signum() == 1
    val awaitingIncome get() = status == TripStatus.COMPLETED && recordedIncome == null
    val hasVerifiedCardCompletion get() = status == TripStatus.COMPLETED && evaluation.offer.platform == Platform.DIDI &&
        automaticTracking?.let { proof ->
            val shown = proof.cardFinishObservedAt
            val completed = proof.cardCompletedAt
            shown != null && completed != null && shown >= proof.acceptedAt && completed == finishedAt && completed - shown in 0..120_000
        } == true
}
/** Local automation evidence; defaults keep older/manual records compatible and untouched. */
@Serializable data class AutomaticTripTracking(
    val acceptedAt: Long, val cashToCollect: BigDecimal? = null, val driverIncome: BigDecimal? = null,
    val settlementObservedAt: Long? = null, val confirmationObservedAt: Long? = null,
    val cardFinishObservedAt: Long? = null, val cardCompletedAt: Long? = null
)
@Serializable enum class ExpenseCategory { FUEL, MAINTENANCE, TOLL, WASH, FOOD, OTHER }
@Serializable data class Expense(
    val id: String = java.util.UUID.randomUUID().toString(), val country: Country,
    val category: ExpenseCategory, val amount: BigDecimal, val timestamp: Long = System.currentTimeMillis(),
    val quantity: Double? = null, val odometer: Double? = null, val notes: String = ""
)
@Serializable data class ExtraIncome(
    val id: String = java.util.UUID.randomUUID().toString(), val country: Country,
    val amount: BigDecimal, val notes: String, val timestamp: Long = System.currentTimeMillis()
)
@Serializable data class Shift(val id: String = java.util.UUID.randomUUID().toString(), val startedAt: Long, val endedAt: Long? = null)
@Serializable data class Parking(val latitude: Double, val longitude: Double, val savedAt: Long)
@Serializable data class Entitlement(val active: Boolean = false, val expiresAt: Long = 0, val verifiedAt: Long = 0, val status: String = "UNCONFIGURED") {
    fun permitsAnalysis(now: Long) = active && now >= verifiedAt && now < expiresAt && now - verifiedAt < 86_400_000L
}
@Serializable data class PurchaseRequest(val purchaseToken: String, val productId: String)
@Serializable data class ApiError(val error: String)
