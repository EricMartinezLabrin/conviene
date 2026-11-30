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
    val configured: Boolean = false
) {
    fun validate() {
        require(efficiency.isFinite() && efficiency > 0) { "El rendimiento debe ser mayor que cero" }
        require(energyPrice > BigDecimal.ZERO) { "Ingresa el precio de energía" }
        require(maintenancePerKm >= BigDecimal.ZERO) { "El mantenimiento no puede ser negativo" }
        require(yellowKm > BigDecimal.ZERO && yellowHour > BigDecimal.ZERO) { "Define los mínimos amarillos" }
        require(greenKm >= yellowKm && greenHour >= yellowHour) { "Los mínimos verdes deben ser mayores o iguales a los amarillos" }
        require(maxPickupKm.isFinite() && maxPickupKm >= 0 && dailyGoal > BigDecimal.ZERO) { "Revisa recogida y meta diaria" }
        require(commissions.values.all { it >= BigDecimal.ZERO && it < BigDecimal.ONE }) { "Comisión entre 0 y menos de 100%" }
        require(overlaySeconds in 3..60) { "Duración entre 3 y 60 segundos" }
        require(enabled.isNotEmpty() && (country != Country.CL || Platform.DIDI !in enabled)) { "Selecciona plataformas válidas para el país" }
    }
}
@Serializable data class Offer(
    val id: String = java.util.UUID.randomUUID().toString(),
    val platform: Platform, val country: Country, val fare: BigDecimal,
    val pickupKm: Double?, val tripKm: Double?, val pickupMinutes: Double?, val tripMinutes: Double?,
    val timestamp: Long = System.currentTimeMillis(), val simulated: Boolean = false
) {
    val totalKm get() = if (pickupKm != null && tripKm != null) pickupKm + tripKm else null
    val totalMinutes get() = if (pickupMinutes != null && tripMinutes != null) pickupMinutes + tripMinutes else null
    val signature get() = "$platform|$country|$fare|$pickupKm|$tripKm|$pickupMinutes|$tripMinutes"
}
@Serializable enum class Level { HIGH, MEDIUM, LOW, UNKNOWN }
@Serializable data class Evaluation(
    val offer: Offer, val config: DriverConfig, val level: Level,
    val income: BigDecimal? = null, val energyCost: BigDecimal? = null,
    val maintenanceCost: BigDecimal? = null, val net: BigDecimal? = null,
    val perKm: BigDecimal? = null, val perHour: BigDecimal? = null,
    val ratedOnOfferedPayment: Boolean = false
) {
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
    val notes: String = ""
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
