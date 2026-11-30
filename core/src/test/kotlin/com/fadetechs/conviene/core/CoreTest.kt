package com.fadetechs.conviene.core

import kotlin.test.*

class CoreTest {
    private val config = DriverConfig(energyPrice = decimal("20"), efficiency = 10.0, maintenancePerKm = decimal("1"), greenKm = decimal("6"), greenHour = decimal("180"), yellowKm = decimal("4"), yellowHour = decimal("100"), dailyGoal = decimal("1000"), configured = true)
    private fun offer(fare: String = "100") = Offer(platform = Platform.UBER, country = Country.MX, fare = decimal(fare), pickupKm = 1.0, tripKm = 9.0, pickupMinutes = 2.0, tripMinutes = 18.0)
    @Test fun netAndThresholds() {
        val e = Profitability.evaluate(offer(), config)
        assertEquals(Level.HIGH, e.level)
        assertEquals(0, decimal("70").compareTo(e.net))
        assertEquals(Level.MEDIUM, Profitability.evaluate(offer("50"), config).level)
        assertEquals(Level.LOW, Profitability.evaluate(offer("30"), config).level)
    }
    @Test fun yellowRequiresBoth() { assertEquals(Level.LOW, Profitability.evaluate(offer().copy(tripMinutes = 98.0), config).level) }
    @Test fun unknownNotZero() { assertEquals(Level.UNKNOWN, Profitability.evaluate(offer().copy(pickupKm = null), config).level) }
    @Test fun invalidConfigRejected() { assertFailsWith<IllegalArgumentException> { config.copy(efficiency = Double.NaN).validate() } }
    @Test fun commissionAndSnapshot() {
        val evaluation = Profitability.evaluate(offer(), config.copy(commissions = mapOf(Platform.UBER to decimal("0.25"))))
        assertEquals(0, decimal("45").compareTo(evaluation.net))
        assertEquals(decimal("20"), evaluation.config.energyPrice)
    }
    @Test fun energyAndPickup() {
        assertEquals(Level.MEDIUM, Profitability.evaluate(offer().copy(pickupKm = 4.0, tripKm = 6.0), config).level)
        assertEquals(Level.HIGH, Profitability.evaluate(offer(), config.copy(energy = Energy.ELECTRIC)).level)
    }
    @Test fun noDoubleDeduction() {
        val trip = Trip(evaluation = Profitability.evaluate(offer(), config), status = TripStatus.COMPLETED, finalIncome = decimal("100"))
        val report = Finance.summarize(listOf(trip), listOf(Expense(country = Country.MX, category = ExpenseCategory.FUEL, amount = decimal("20"))), emptyList())
        assertEquals(0, decimal("70").compareTo(report.estimatedNet))
        assertEquals(0, decimal("80").compareTo(report.cashNet))
    }
    @Test fun dedupeAndNewSession() {
        val tracker = ScreenOfferTracker(); val first = tracker.update(listOf(ScreenOffer(offer()))).single().offer
        assertEquals(first, tracker.update(listOf(ScreenOffer(offer()))).single().offer)
        assertEquals(first.id, tracker.update(listOf(ScreenOffer(offer("110")))).single().offer.id)
        tracker.clear(); assertNotEquals(first.id, tracker.update(listOf(ScreenOffer(offer("110")))).single().offer.id)
    }
    @Test fun regionalParsersAndAmbiguity() {
        val parser = OfferParser()
        fun nodes(price: String) = listOf(ScreenText("Aceptar $price", 0), ScreenText("Recogida 850 m · 3 min", 10), ScreenText("Viaje 9 km · 1 h 15 min", 20))
        for (platform in Platform.entries) {
            val result = parser.parse(platform, Country.MX, nodes("$1,250.50"))!!
            assertEquals(decimal("1250.50"), result.fare); assertEquals(0.85, result.pickupKm); assertEquals(75.0, result.tripMinutes)
        }
        assertEquals(decimal("12500"), parser.parse(Platform.UBER, Country.CL, nodes("$12.500"))!!.fare)
        assertNull(parser.parse(Platform.UBER, Country.MX, nodes("$100 $200")))
        assertNull(parser.parse(Platform.UBER, Country.MX, listOf(ScreenText("Saldo $100"))))
    }
    @Test fun subscriptionDoesNotExtendOfflinePastExpiry() {
        val e = Entitlement(true, 2000, 1000, "ACTIVE")
        assertTrue(e.permitsAnalysis(1500)); assertFalse(e.permitsAnalysis(2000)); assertFalse(e.permitsAnalysis(900))
    }
}
