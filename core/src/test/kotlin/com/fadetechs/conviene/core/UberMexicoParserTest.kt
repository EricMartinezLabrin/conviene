package com.fadetechs.conviene.core

import kotlin.test.*

/** Anonymous reproductions of the user's three UberX cards, without passenger/location data. */
class UberMexicoParserTest {
    private val parser = OfferParser()
    private val config = DriverConfig(energyPrice = decimal("20"), efficiency = 10.0,
        maintenancePerKm = decimal("1"), greenKm = decimal("8"), greenHour = decimal("140"),
        yellowKm = decimal("6"), yellowHour = decimal("100"), dailyGoal = decimal("1000"), configured = true)
    private fun row(text: String, y: Int, left: Int = 40, width: Int = 600) = ScreenText(text, y, left, right = left + width, bottom = y + 35)
    private fun card(fare: String = "53.73", rate: String = "5.54", pickup: String = "15 min (5.4 km)", trip: String = "12 min (4.3 km)", start: Int = 550) =
        listOf(row("UberX", start), row("$$fare", start + 80), row("$$rate/km est.", start + 150),
            row("4.91 (187)", start + 210), row(pickup, start + 300), row("Origen de prueba", start + 350),
            row(trip, start + 410), row("Destino de prueba", start + 460), row("Me interesa", start + 550))
    @Test fun suppliedRadarAndNormalRequestsUseBothLegsAndOfferedFare() {
        data class Sample(val fare: String, val rate: String, val pickup: String, val trip: String, val km: Double, val min: Double, val hour: String, val level: Level)
        val cases = listOf(
            Sample("53.73", "5.54", "15 min (5.4 km)", "12 min (4.3 km)", 9.7, 27.0, "119.40", Level.LOW),
            Sample("58.70", "5.59", "14 min (5.7 km)", "14 min (4.8 km)", 10.5, 28.0, "125.79", Level.LOW),
            Sample("45.50", "9.10", "6 min (1.6 km)", "10 min (3.4 km)", 5.0, 16.0, "170.63", Level.HIGH))
        for(s in cases) {
            val nodes = listOf(row("Radar de solicitud de viaje", 80), row("Ya lo he visto", 450)) + card(s.fare, s.rate, s.pickup, s.trip)
            val found = parser.parseOffers(Platform.UBER, Country.MX, nodes).single()
            val e = Profitability.evaluate(found.offer, config)
            assertEquals(decimal(s.fare), found.offer.fare)
            assertEquals(s.km, found.offer.totalKm!!, 0.000001)
            assertEquals(s.min, found.offer.totalMinutes)
            assertEquals(s.rate, e.offeredPerKm!!.money(Country.MX).toPlainString())
            assertEquals(s.hour, e.offeredPerHour!!.money(Country.MX).toPlainString())
            assertEquals(s.level, e.level)
            assertNotNull(found.cardBounds)
        }
        // Normal requests have no radar heading or generic "solicitud"/"aceptar" trigger.
        assertEquals(decimal("45.50"), parser.parse(Platform.UBER, Country.MX, card("45.50", "9.10", "6 min (1.6 km)", "10 min (3.4 km)"))!!.fare)
    }
    @Test fun informationalRatesAreExcludedEvenWhenTheyShareFareRow() {
        val nodes = card().filterNot { it.text == "$53.73" || it.text.contains("/km") } + row("$53.73  $5.54 / km est.  $119.40/h", 630)
        val offer = parser.parse(Platform.UBER, Country.MX, nodes)!!
        assertEquals(decimal("53.73"), offer.fare)
        assertEquals(9.7, offer.totalKm!!, 0.000001)
        assertTrue(parser.parseOffers(Platform.UBER, Country.MX, card() + row("$99.00", 1200)).isEmpty())
        assertTrue(parser.parseOffers(Platform.UBER, Country.MX, card().filterNot { it.text == "$53.73" }).isEmpty())
    }
    @Test fun accessibilityFragmentsJoinOnTheirActualRowsAndSupportMeters() {
        val nodes = card(pickup = "4 min (850 m)", trip = "1 h 5 min (4,3 km)").filterNot { it.text == "$53.73" || it.text.startsWith("4 min") } +
            row("$", 630, 40, 35) + row("53.73", 630, 90, 150) + row("4 min", 850, 40, 130) + row("(850 m)", 850, 190, 170)
        val offer = parser.parse(Platform.UBER, Country.MX, nodes)!!
        assertEquals(0.85, offer.pickupKm)
        assertEquals(4.3, offer.tripKm)
        assertEquals(69.0, offer.totalMinutes)
    }
    @Test fun multipleCardsStaySeparateAndNeverBorrowActionOrLegs() {
        val first = card(start = 100)
        val second = card("45.50", "9.10", "6 min (1.6 km)", "10 min (3.4 km)", start = 900)
        val offers = parser.parseOffers(Platform.UBER, Country.MX, first + second)
        assertEquals(listOf(decimal("53.73"), decimal("45.50")), offers.map { it.offer.fare })
        assertTrue(offers[0].cardBounds!!.bottom < offers[1].cardBounds!!.top)
        assertNull(parser.parse(Platform.UBER, Country.MX, first + second))
        assertEquals(decimal("45.50"), parser.parseOffers(Platform.UBER, Country.MX, first.filterNot { it.text == "Me interesa" } + second).single().offer.fare)
        assertTrue(parser.parseOffers(Platform.UBER, Country.MX, (first + second).map { ScreenText(it.text) }).isEmpty())
    }
    @Test fun groupedAccessibilityParentsDoNotDuplicateOrMixCards() {
        val nodes = card()
        val parent = ScreenText(nodes.joinToString(" ") { it.text }, 530, 20, right = 700, bottom = 1200)
        assertEquals(1, parser.parseOffers(Platform.UBER, Country.MX, nodes + parent).size)
        val multiline = ScreenText(nodes.joinToString("\n") { it.text })
        assertEquals(decimal("53.73"), parser.parseOffers(Platform.UBER, Country.MX, listOf(multiline)).single().offer.fare)
    }
    @Test fun missingLegsStayUnknownAndAmbiguousOrInactiveScreensAreRejected() {
        val oneLeg = card().filterNot { it.text == "12 min (4.3 km)" }
        val incomplete = parser.parse(Platform.UBER, Country.MX, oneLeg)!!
        assertEquals(Level.UNKNOWN, Profitability.evaluate(incomplete, config).level)
        assertNull(incomplete.totalKm)
        assertTrue(parser.parseOffers(Platform.UBER, Country.MX, card() + row("3 min (1 km)", 1200)).isEmpty())
        assertTrue(parser.parseOffers(Platform.UBER, Country.MX, card().filterNot { it.text == "Me interesa" }).isEmpty())
        assertTrue(parser.parseOffers(Platform.UBER, Country.MX, card() + row("Viaje no disponible", 1200)).isEmpty())
        assertTrue(parser.parseOffers(Platform.UBER, Country.MX, listOf(row("Radar de solicitud de viaje", 50), row("Saldo $53.73", 200))).isEmpty())
    }
    @Test fun uberAdapterIsNotUsedForOtherPlatformsOrGenericLegacyLayouts() {
        assertTrue(parser.parseOffers(Platform.DIDI, Country.MX, card()).isEmpty())
        assertTrue(parser.parseOffers(Platform.INDRIVE, Country.MX, card()).isEmpty())
        val legacy = listOf(ScreenText("Aceptar $100"), ScreenText("Recogida 1 km 2 min", 10), ScreenText("Viaje 9 km 18 min", 20))
        assertEquals(10.0, parser.parse(Platform.UBER, Country.MX, legacy)!!.totalKm)
    }
    @Test fun connectedMapWithSurgeAndEtaBubblesIsNotAnOffer() {
        val map = listOf(row("$0.00", 100), row("$6.00", 400), row("1-5 min", 450), row("1-3 min", 550),
            row("1-7 min", 700), row("Estás conectado", 1200), row("Socio de la App", 1300),
            row("Nivel Diamante", 1350), row("Preferencias de solicitudes", 1450))
        assertTrue(parser.parseOffers(Platform.UBER, Country.MX, map).isEmpty())
        assertTrue(parser.isUberIdleScreen(map))
        assertFalse(parser.isUberIdleScreen(map + card()))
        assertTrue(parser.parseOffers(Platform.UBER, Country.MX, map + row("Aceptar efectivo", 1500)).isEmpty())
        assertTrue(parser.parseOffers(Platform.UBER, Country.MX, map + row("Exclusivo", 1500)).isEmpty())
    }
    @Test fun latestInterestAndExclusiveAcceptCardsStillUseExactTotals() {
        val interest = parser.parse(Platform.UBER, Country.MX, card("60.23", "5.53", "15 min (5.2 km)", "16 min (5.7 km)"))!!
        val interestResult = Profitability.evaluate(interest, config)
        assertEquals(10.9, interest.totalKm!!, 0.000001)
        assertEquals(31.0, interest.totalMinutes)
        assertEquals("116.57", interestResult.offeredPerHour!!.money(Country.MX).toPlainString())
        val exclusive = card("59.38", "8.48", "3 min (0.6 km)", "17 min (6.4 km)").map {
            it.copy(text = when(it.text) { "UberX" -> "UberX Exclusivo"; "Me interesa" -> "Aceptar"; else -> it.text })
        }
        val accepted = parser.parse(Platform.UBER, Country.MX, exclusive)!!
        assertEquals(7.0, accepted.totalKm)
        assertEquals(20.0, accepted.totalMinutes)
        assertEquals("178.14", Profitability.evaluate(accepted, config).offeredPerHour!!.money(Country.MX).toPlainString())
    }
}
