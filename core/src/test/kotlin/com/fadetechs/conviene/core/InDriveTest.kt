package com.fadetechs.conviene.core

import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlin.test.*

class InDriveTest {
    private val parser = OfferParser()
    private val config = DriverConfig(energyPrice = decimal("20"), efficiency = 10.0, maintenancePerKm = decimal("1"),
        greenKm = decimal("6"), yellowKm = decimal("4"), greenHour = decimal("5000"), yellowHour = decimal("2000"),
        dailyGoal = decimal("1000"), configured = true)
    private fun row(text: String, y: Int, left: Int = 30, width: Int = 650, height: Int = 30) = ScreenText(text, y, left, right = left + width, bottom = y + height)
    private fun card(price: String = "50", kind: String = "Viaje", pickup: String = "0.7 km", trip: String = "6.0 km", payment: String? = null, y: Int = 100) =
        listOfNotNull(row(listOfNotNull(payment, kind).joinToString(" "), y), row("MXN$price", y + 55),
            row("Origen de prueba $pickup", y + 140), row("Destino de prueba $trip", y + 200), row("5.0 (10)", y + 260))
    private fun offer(payment: PaymentMethod = PaymentMethod.CASH, kind: ServiceType = ServiceType.RIDE, fare: String = "100") =
        Offer(platform = Platform.INDRIVE, country = Country.MX, fare = decimal(fare), pickupKm = 1.0, tripKm = 9.0,
            pickupMinutes = null, tripMinutes = null, paymentMethod = payment, serviceType = kind)

    @Test fun suppliedMixedListHasThreeIndependentOffersWithoutInventedTimes() {
        val nodes = listOf(row("Ocupado", 10), row("Resuelve estos problemas para evitar perder solicitudes", 50)) +
            card(kind = "Repartidor") + card("90", "Viaje", "1.9 km", "12.3 km", y = 500) +
            card("78", "Viaje+", "4.0 km", "7.7 km", y = 1000) + row("Solicitudes de viaje", 1400)
        val values = parser.parseOffers(Platform.INDRIVE, Country.MX, nodes)
        assertEquals(listOf(decimal("50"), decimal("90"), decimal("78")), values.map { it.offer.fare })
        assertEquals(listOf(ServiceType.DELIVERY, ServiceType.RIDE, ServiceType.RIDE_PLUS), values.map { it.offer.serviceType })
        assertEquals(listOf("7.46", "6.34", "6.67"), values.map { Profitability.evaluate(it.offer, config).offeredPerKm!!.money(Country.MX).toPlainString() })
        assertTrue(values.all { it.offer.totalMinutes == null && it.offer.paymentMethod == PaymentMethod.UNKNOWN && it.cardBounds != null })
        assertTrue(values[0].cardBounds!!.bottom < values[1].cardBounds!!.top)
        assertNull(parser.parse(Platform.INDRIVE, Country.MX, nodes))
    }
    @Test fun speiCardsDoNotBorrowPaymentOrServiceFromNextCard() {
        val nodes = card("78", "Viaje+", "4.0 km", "7.7 km").filterNot { it.text == "Viaje+" } +
            card("50", "Viaje", "4.4 km", "4.3 km", "SPEI", 500) + card("80", "Viaje", "4.8 km", "9.8 km", "SPEI", 1000) +
            row("Solicitudes de viaje", 1400)
        val values = parser.parseOffers(Platform.INDRIVE, Country.MX, nodes)
        assertEquals(3, values.size)
        assertEquals(PaymentMethod.UNKNOWN, values[0].offer.paymentMethod)
        assertEquals(ServiceType.UNKNOWN, values[0].offer.serviceType)
        assertEquals(PaymentMethod.SPEI, values[1].offer.paymentMethod)
        assertEquals(8.7, values[1].offer.totalKm!!, 0.00001)
        assertEquals(14.6, values[2].offer.totalKm!!, 0.00001)
        assertEquals("5.75", Profitability.evaluate(values[1].offer, config).offeredPerKm!!.money(Country.MX).toPlainString())
        assertEquals("5.48", Profitability.evaluate(values[2].offer, config).offeredPerKm!!.money(Country.MX).toPlainString())
    }
    @Test fun explicitCashCardAndCurrencyFragmentsAreReadWithinOneCard() {
        val nodes = card(payment = "Efectivo").filterNot { it.text == "MXN50" } +
            row("MXN", 180, 30, 70, 20) + row("50", 155, 105, 90, 50)
        val parsed = parser.parse(Platform.INDRIVE, Country.MX, nodes)!!
        assertEquals(decimal("50"), parsed.fare)
        assertEquals(PaymentMethod.CASH, parsed.paymentMethod)
        assertEquals(PaymentMethod.CARD, parser.parse(Platform.INDRIVE, Country.MX, card(payment = "Tarjeta"))!!.paymentMethod)
        assertEquals(PaymentMethod.SPEI, parser.parse(Platform.INDRIVE, Country.MX, card(payment = "SPEI").map { it.copy(text = it.text.replace("SPEI Viaje", "SPEIViaje")) })!!.paymentMethod)
        assertEquals(PaymentMethod.UNKNOWN, parser.parse(Platform.INDRIVE, Country.MX, card(payment = "SPEI") + row("Efectivo", 180))!!.paymentMethod)
        assertEquals(PaymentMethod.UNKNOWN, parser.parse(Platform.INDRIVE, Country.MX, card().map { it.copy(text = it.text.replace("Origen de prueba", "Calle SPEI")) })!!.paymentMethod)
    }
    @Test fun missingOrExtraDistanceIsNeverGuessedAndWalletIsNotAnOffer() {
        val missing = parser.parse(Platform.INDRIVE, Country.MX, card().filterNot { it.text.startsWith("Destino") })!!
        assertNull(missing.totalKm)
        assertEquals(Level.UNKNOWN, Profitability.evaluate(missing, config).level)
        assertTrue(parser.parseOffers(Platform.INDRIVE, Country.MX, card() + row("1 km", 390)).isEmpty())
        assertTrue(parser.parseOffers(Platform.INDRIVE, Country.MX, listOf(row("Cartera", 10), row("Saldo MXN50", 100))).isEmpty())
        assertTrue(parser.parseOffers(Platform.INDRIVE, Country.MX, listOf(row("Cartera", 10), row("Saldo MXN50", 100), row("4 km", 200), row("5 km", 300), row("Solicitudes de viaje", 500))).isEmpty())
        assertTrue(parser.parseOffers(Platform.INDRIVE, Country.MX, (card() + card("90", y = 600)).map { ScreenText(it.text) }).isEmpty())
    }
    @Test fun groupedParentIsIgnoredWhenPreciseCardRowsExist() {
        val rows = card(payment = "SPEI")
        val parent = ScreenText(rows.joinToString(" ") { it.text }, 90, 10, right = 700, bottom = 420)
        assertEquals(1, parser.parseOffers(Platform.INDRIVE, Country.MX, rows + parent).size)
    }
    @Test fun cashOnlyRejectsSpeiAndCardDespiteExcellentPay() {
        val cashOnly = config.copy(inDrivePayments = setOf(PaymentMethod.CASH))
        for(method in listOf(PaymentMethod.SPEI, PaymentMethod.CARD)) {
            val e = Profitability.evaluate(offer(method, fare = "1000"), cashOnly)
            assertEquals(Level.LOW, e.level)
            assertTrue(EvaluationReason.PAYMENT_MISMATCH in e.reasons)
            assertNotNull(e.net)
        }
        assertEquals(Level.HIGH, Profitability.evaluate(offer(), cashOnly).level)
    }
    @Test fun rideOnlyRejectsDeliveryAndRidePlusAsDistinctSelections() {
        val rideOnly = config.copy(inDriveServices = setOf(ServiceType.RIDE))
        for(service in listOf(ServiceType.DELIVERY, ServiceType.RIDE_PLUS)) {
            val e = Profitability.evaluate(offer(kind = service), rideOnly)
            assertEquals(Level.LOW, e.level)
            assertTrue(EvaluationReason.SERVICE_MISMATCH in e.reasons)
        }
        assertEquals(Level.HIGH, Profitability.evaluate(offer(), rideOnly).level)
    }
    @Test fun unidentifiedFilteredFieldsAreUnknownButConfirmedMismatchStillRejects() {
        val filtered = config.copy(inDrivePayments = setOf(PaymentMethod.CASH), inDriveServices = setOf(ServiceType.RIDE))
        val missing = Profitability.evaluate(offer(PaymentMethod.UNKNOWN), filtered)
        assertEquals(Level.UNKNOWN, missing.level)
        assertEquals(listOf(EvaluationReason.PAYMENT_UNKNOWN), missing.reasons)
        val wrongService = Profitability.evaluate(offer(PaymentMethod.UNKNOWN, ServiceType.DELIVERY), filtered)
        assertEquals(Level.LOW, wrongService.level)
        assertTrue(EvaluationReason.SERVICE_MISMATCH in wrongService.reasons)
        assertEquals(Level.HIGH, Profitability.evaluate(offer(PaymentMethod.UNKNOWN, ServiceType.UNKNOWN), config).level)
    }
    @Test fun distanceOnlyKeepsCostsAndNeverProducesHourlyPayOrMadeUpMinutes() {
        val e = Profitability.evaluate(offer(), config)
        assertEquals(Level.HIGH, e.level)
        assertTrue(e.distanceOnly)
        assertEquals(0, decimal("70").compareTo(e.net))
        assertEquals(0, decimal("10").compareTo(e.offeredPerKm))
        assertNull(e.perHour); assertNull(e.offeredPerHour); assertNull(e.offer.totalMinutes)
        assertEquals(Level.LOW, Profitability.evaluate(offer(fare = "30"), config).level)
        assertEquals(Level.MEDIUM, Profitability.evaluate(offer().copy(pickupKm = 4.0, tripKm = 6.0), config).level)
        for(platform in listOf(Platform.UBER, Platform.DIDI)) {
            val unchanged = Profitability.evaluate(offer(PaymentMethod.SPEI, ServiceType.DELIVERY).copy(platform = platform, pickupMinutes = 2.0, tripMinutes = 18.0), config.copy(inDrivePayments = setOf(PaymentMethod.CASH), inDriveServices = setOf(ServiceType.RIDE)))
            assertTrue(unchanged.reasons.isEmpty())
            assertEquals(Level.LOW, unchanged.level) // Hourly minimum remains mandatory outside inDrive.
            assertEquals(Level.UNKNOWN, Profitability.evaluate(offer().copy(platform = platform), config).level)
        }
    }
    @Test fun oldSnapshotsKeepPermissiveDefaultsAndNewPreferencesRoundTrip() {
        val legacy = """{"platform":"INDRIVE","country":"MX","fare":"50","pickupKm":0.7,"tripKm":6.0,"pickupMinutes":null,"tripMinutes":null}"""
        assertEquals(PaymentMethod.UNKNOWN, Json.decodeFromString<Offer>(legacy).paymentMethod)
        assertEquals(PaymentMethod.known, Json.decodeFromString<DriverConfig>("{}").inDrivePayments)
        val e = Profitability.evaluate(offer(PaymentMethod.SPEI), config.copy(inDrivePayments = setOf(PaymentMethod.CASH)))
        assertEquals(e, Json.decodeFromString<Evaluation>(Json.encodeToString(e)))
        assertFailsWith<IllegalArgumentException> { config.copy(inDrivePayments = emptySet()).validate() }
        config.copy(enabled = setOf(Platform.INDRIVE), greenHour = decimal("0"), yellowHour = decimal("0")).validate()
    }
    @Test fun duplicateLogisticsStaySeparateAndUnknownPaymentCanBeRefined() {
        val tracker = ScreenOfferTracker()
        val first = ScreenOffer(offer(PaymentMethod.CASH), ScreenBounds(0, 100, 700, 400))
        val second = ScreenOffer(offer(PaymentMethod.SPEI), ScreenBounds(0, 600, 700, 900))
        val originals = tracker.update(listOf(first, second))
        val reordered = tracker.update(listOf(second, first))
        assertEquals(originals.reversed().map { it.offer.id }, reordered.map { it.offer.id })
        assertNotEquals(originals[0].offer.id, originals[1].offer.id)
        tracker.clear()
        val unknown = tracker.update(listOf(first.copy(offer = first.offer.copy(paymentMethod = PaymentMethod.UNKNOWN)))).single()
        assertEquals(unknown.offer.id, tracker.update(listOf(first)).single().offer.id)
    }
    @Test fun financeDoesNotDivideUntimedTripIncomeByOtherTripsMinutes() {
        val undated = Trip(evaluation = Profitability.evaluate(offer(), config), status = TripStatus.COMPLETED, finalIncome = decimal("100"))
        val timed = undated.copy(id = "timed", evaluation = Profitability.evaluate(offer().copy(platform = Platform.UBER, pickupMinutes = 2.0, tripMinutes = 18.0), config))
        val summary = Finance.summarize(listOf(undated, timed), emptyList(), emptyList())
        assertEquals(0, decimal("140").compareTo(summary.estimatedNet))
        assertFalse(summary.completeDurations)
        assertNull(summary.perHour)
        assertEquals(20.0, summary.totalMinutes)
    }
}
