package com.fadetechs.conviene.core

import kotlin.test.*
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString

class OfferedPaymentTest {
    private val config = DriverConfig(energyPrice = decimal("25"), efficiency = 10.0,
        maintenancePerKm = decimal("1"), greenKm = decimal("6"), greenHour = decimal("140"),
        yellowKm = decimal("4"), yellowHour = decimal("100"), dailyGoal = decimal("1000"), configured = true)
    private fun row(text: String, y: Int) = ScreenText(text, y, 20, right = 700, bottom = y + 35)
    private fun card(fare: String, pickup: String, trip: String, header: String = "Pon Tu Precio Nuevo", start: Int = 100) =
        listOf(row(header, start), row("$$fare", start + 60), row(pickup, start + 160), row(trip, start + 240),
            row(if(header == "Express") "Tomar viaje" else "Aceptar $$fare", start + 330))
    @Test fun suppliedSamplesIncludeBothLegsAndExactCents() {
        data class Sample(val fare: String, val pickup: String, val trip: String, val km: Double, val min: Double, val rateKm: String, val rateHour: String)
        val cases = listOf(
            Sample("38.69", "7 min (2.3 km)", "10 min (3.6 km)", 5.9, 17.0, "6.56", "136.55"),
            Sample("164.04", "10 min (4.1 km)", "30 min (17.9 km)", 22.0, 40.0, "7.46", "246.06"),
            Sample("37.89", "5 min (1.3 km)", "10 min (4.7 km)", 6.0, 15.0, "6.32", "151.56"),
            Sample("37.89", "6 min (1.2 km)", "10 min (4.7 km)", 5.9, 16.0, "6.42", "142.09"),
            Sample("54.19", "8 min (2.4 km)", "13 min (5.5 km)", 7.9, 21.0, "6.86", "154.83"))
        for(s in cases) {
            val offer = OfferParser().parseOffers(Platform.DIDI, Country.MX, card(s.fare, s.pickup, s.trip)).single().offer
            val value = Profitability.evaluate(offer, config)
            assertEquals(s.km, offer.totalKm!!, 0.000001)
            assertEquals(s.min, offer.totalMinutes)
            assertEquals(s.rateKm, value.offeredPerKm!!.money(Country.MX).toPlainString())
            assertEquals(s.rateHour, value.offeredPerHour!!.money(Country.MX).toPlainString())
        }
    }
    @Test fun costsAndCommissionDoNotChangeOfferedVerdict() {
        val offer = OfferParser().parseOffers(Platform.DIDI, Country.MX, card("37.89", "5 min (1.3 km)", "10 min (4.7 km)")).single().offer
        val ordinary = Profitability.evaluate(offer, config)
        val expensive = Profitability.evaluate(offer, config.copy(maintenancePerKm = decimal("50"), commissions = mapOf(Platform.DIDI to decimal("0.2"))))
        assertEquals(Level.HIGH, ordinary.level)
        assertEquals(ordinary.level, expensive.level)
        assertEquals(ordinary.offeredPerKm, expensive.offeredPerKm)
        assertTrue(expensive.net!! < decimal("0"))
    }
    @Test fun expressAndNegotiationStaySeparateAndSupplementIsNotAdded() {
        val nodes = listOf(row("Centro de viajes", 20)) +
            card("164.04", "10 min (4.1 km)", "30 min (17.9 km)", "Express") + row("$16.00", 170) +
            card("54.19", "8 min (2.4 km)", "13 min (5.5 km)", start = 650)
        val values = OfferParser().parseOffers(Platform.DIDI, Country.MX, nodes)
        assertEquals(listOf(decimal("164.04"), decimal("54.19")), values.map { it.offer.fare })
        assertEquals(22.0, values[0].offer.totalKm)
        assertEquals(7.9, values[1].offer.totalKm)
        assertTrue(values[0].cardBounds!!.bottom < values[1].cardBounds!!.top)
        assertEquals(decimal("164.04"), OfferParser().parseOffers(Platform.DIDI, Country.MX, nodes.take(7).filterNot { it.text == "Centro de viajes" }).single().offer.fare)
    }
    @Test fun clippedPreviousCardAndUnavailableCardAreExcluded() {
        val cropped = listOf(row("9 min (2.5 km)", 10), row("14 min (6.1 km)", 50), row("Tomar viaje", 90))
        val active = card("54.19", "8 min (2.4 km)", "13 min (5.5 km)", start = 200)
        val expired = card("38.69", "7 min (2.3 km)", "10 min (3.6 km)", start = 800) + row("Otro conductor aceptó el viaje", 1200)
        val offers = OfferParser().parseOffers(Platform.DIDI, Country.MX, cropped + active + expired)
        assertEquals(1, offers.size)
        assertEquals(decimal("54.19"), offers.single().offer.fare)
        assertEquals(7.9, offers.single().offer.totalKm)
    }
    @Test fun incompleteLegsStayUnknownAndOldSnapshotsKeepTheirBasis() {
        val offer = OfferParser().parseOffers(Platform.DIDI, Country.MX, card("37.89", "5 min", "10 min (4.7 km)")).single().offer
        val value = Profitability.evaluate(offer, config)
        assertEquals(Level.UNKNOWN, value.level)
        assertNull(value.offeredPerKm)
        val json = Json.encodeToString(value.copy(ratedOnOfferedPayment = false))
        assertFalse(Json.decodeFromString<Evaluation>(json).ratedOnOfferedPayment)
        val complete = offer.copy(pickupKm = 1.3, tripKm = 4.7, pickupMinutes = 5.0, tripMinutes = 10.0)
        assertTrue(Json.decodeFromString<Evaluation>(Json.encodeToString(Profitability.evaluate(complete, config))).ratedOnOfferedPayment)
    }
}
