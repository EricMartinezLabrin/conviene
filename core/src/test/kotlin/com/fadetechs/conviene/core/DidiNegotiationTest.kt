package com.fadetechs.conviene.core

import kotlin.test.*

/** Reproductions of supplied labels and numbers; passenger addresses are intentionally omitted. */
class DidiNegotiationTest {
    private val parser = OfferParser()
    private fun row(text: String, top: Int, left: Int = 40, width: Int = 600) = ScreenText(text, top, left, right = left + width, bottom = top + 35)
    private fun single(accept: String = "Aceptar $76.90") = listOf(
        row("Pon Tu Precio", 450), row("$76.90", 550), row("1 punto", 650), row("Tarjeta bancaria verificada", 820),
        row("3 min (692 m)", 910), row("20 min (8.8 km)", 1080), row(accept, 1270), row("$82.90 $85.90 $88.90", 1380))
    fun listCards() = listOf(row("Centro de viajes", 100), row("Elige un viaje", 200),
        row("Pon Tu Precio Nuevo", 310), row("$72.55", 385), row("5.00 · 11 viajes · Perfil avanzado", 470),
        row("(8 min 2.7 km)", 550), row("(16 min 10.7 km)", 645), row("Aceptar $72.55", 740), row("$78.55 $81.55 $84.55", 850),
        row("Pon Tu Precio Nuevo", 990), row("$76.90", 1080), row("4.88 · 184 viajes", 1170), row("Tarjeta bancaria verificada", 1220),
        row("(4 min 699 m)", 1290), row("(20 min 8.8 km)", 1420))
    @Test fun usesAcceptPriceInsteadOfCounterOffers() {
        val detected = parser.parseOffers(Platform.DIDI, Country.MX, single()).single()
        assertEquals(decimal("76.90"), detected.offer.fare)
        assertEquals(0.692, detected.offer.pickupKm); assertEquals(8.8, detected.offer.tripKm)
        assertEquals(23.0, detected.offer.totalMinutes); assertNotNull(detected.cardBounds)
        assertEquals(decimal("79.10"), parser.parseOffers(Platform.DIDI, Country.MX, single("Aceptar $79.10")).single().offer.fare)
    }
    @Test fun twoVisibleCardsStaySeparateIncludingClippedButton() {
        val detected = parser.parseOffers(Platform.DIDI, Country.MX, listCards())
        assertEquals(2, detected.size)
        assertEquals(decimal("72.55"), detected[0].offer.fare); assertEquals(decimal("76.90"), detected[1].offer.fare)
        assertEquals(13.4, detected[0].offer.totalKm!!, 0.00001)
        assertEquals(9.499, detected[1].offer.totalKm!!, 0.00001)
        assertEquals(24.0, detected[0].offer.totalMinutes); assertEquals(24.0, detected[1].offer.totalMinutes)
        assertTrue(detected[0].cardBounds!!.bottom < detected[1].cardBounds!!.top)
        assertNull(parser.parse(Platform.DIDI, Country.MX, listCards()))
    }
    @Test fun acceptFragmentsJoinOnlyOnSameRow() {
        val rows = single().filterNot { it.text.startsWith("Aceptar") }
        val split = rows + row("Aceptar", 1270, 50, 100) + row("$76.90", 1270, 170, 130)
        assertEquals(decimal("76.90"), parser.parseOffers(Platform.DIDI, Country.MX, split).single().offer.fare)
        assertTrue(parser.parseOffers(Platform.DIDI, Country.MX, rows + row("Aceptar", 1270)).isEmpty())
    }
    @Test fun refusesAmbiguousOrUnlocatedList() {
        assertTrue(parser.parseOffers(Platform.DIDI, Country.MX, listCards().map { ScreenText(it.text) }).isEmpty())
        assertTrue(parser.parseOffers(Platform.DIDI, Country.MX, single() + row("Aceptar $99.00", 1450)).isEmpty())
        assertTrue(parser.parseOffers(Platform.UBER, Country.MX, listCards()).isEmpty())
    }
    @Test fun groupedParentDoesNotDuplicateItsCard() {
        val rows = single()
        val parent = ScreenText(rows.joinToString(" ") { it.text }, 440, 20, right = 700, bottom = 1500)
        assertEquals(1, parser.parseOffers(Platform.DIDI, Country.MX, rows + parent).size)
    }
    @Test fun matchingFollowsScrollReorderAndFareUpdatesWithoutMergingCards() {
        val tracker = ScreenOfferTracker()
        val originals = tracker.update(parser.parseOffers(Platform.DIDI, Country.MX, listCards()))
        val moved = originals.reversed().mapIndexed { index, item -> item.copy(cardBounds = ScreenBounds(0, index * 600, 700, index * 600 + 500)) }
        val matched = tracker.update(moved)
        assertEquals(originals[1].offer.id, matched[0].offer.id)
        assertEquals(originals[0].offer.id, matched[1].offer.id)
        val updated = tracker.update(matched.map { it.copy(offer = it.offer.copy(fare = it.offer.fare + decimal("1"))) })
        assertEquals(matched.map { it.offer.id }, updated.map { it.offer.id })
        val twins = ScreenOfferTracker().update(listOf(originals[0], originals[0].copy(offer = originals[0].offer.copy(id = "second"), cardBounds = originals[1].cardBounds)))
        assertNotEquals(twins[0].offer.id, twins[1].offer.id)
        tracker.clear(); assertNotEquals(originals[0].offer.id, tracker.update(parser.parseOffers(Platform.DIDI, Country.MX, listCards()))[0].offer.id)
    }
    @Test fun acceptanceTargetsClickedCardAndChecksItsPrice() {
        val config = DriverConfig(energyPrice = decimal("20"), efficiency = 10.0, maintenancePerKm = decimal("1"), greenKm = decimal("6"), greenHour = decimal("180"), yellowKm = decimal("4"), yellowHour = decimal("100"), dailyGoal = decimal("1000"), configured = true)
        val values = parser.parseOffers(Platform.DIDI, Country.MX, listCards()).map { ScreenEvaluation(Profitability.evaluate(it.offer, config), it.cardBounds) }
        assertEquals(decimal("76.90"), acceptedEvaluation(values, ScreenBounds(40, 1450, 600, 1454), decimal("76.90"))?.offer?.fare)
        assertNull(acceptedEvaluation(values, null, null))
        assertNull(acceptedEvaluation(values, ScreenBounds(40, 740, 600, 770), decimal("76.90")))
        assertNull(acceptedEvaluation(values, ScreenBounds(40, 950, 600, 970), decimal("72.55")))
    }
}
