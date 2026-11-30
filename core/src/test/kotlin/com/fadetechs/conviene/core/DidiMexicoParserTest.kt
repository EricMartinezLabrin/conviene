package com.fadetechs.conviene.core

import kotlin.test.*

/** Numeric/label transcriptions of the two supplied screenshots. No passenger addresses retained. */
class DidiMexicoParserTest {
    private val parser = OfferParser()
    private fun card(fare: String, detail: String, pickup: String, trip: String) = listOf(
        ScreenText("Más Rápido", 520), ScreenText(fare, 650), ScreenText(detail, 750),
        ScreenText("5.00 · 223 viajes", 840), ScreenText("Tarjeta bancaria verificada", 910),
        ScreenText(pickup, 1000), ScreenText(trip, 1170), ScreenText("Aceptar", 1370)
    )
    private fun parse(nodes: List<ScreenText>) = parser.parse(Platform.DIDI, Country.MX, nodes)
    @Test fun fasterFareScreenshot() {
        val offer = assertNotNull(parse(card("$51.50", "$10.30 de tarifa Más Rápido", "7 min (1.7 km)", "13 min (4.4 km)")))
        assertEquals(decimal("51.50"), offer.fare)
        assertEquals(1.7, offer.pickupKm); assertEquals(4.4, offer.tripKm)
        assertEquals(7.0, offer.pickupMinutes); assertEquals(13.0, offer.tripMinutes)
        assertEquals(6.1, offer.totalKm!!, 0.00001); assertEquals(20.0, offer.totalMinutes)
    }
    @Test fun dynamicBaseFareScreenshot() {
        val offer = assertNotNull(parse(card("$36.02", "$13.52 de tarifa base dinámica", "12 min (3.6 km)", "9 min (3 km)")))
        assertEquals(decimal("36.02"), offer.fare)
        assertEquals(3.6, offer.pickupKm); assertEquals(3.0, offer.tripKm)
        assertEquals(12.0, offer.pickupMinutes); assertEquals(9.0, offer.tripMinutes)
        assertEquals(6.6, offer.totalKm!!, 0.00001); assertEquals(21.0, offer.totalMinutes)
    }
    @Test fun splitOcrNodesAndGroupedAccessibilityText() {
        val nodes = listOf(ScreenText("$51.50", 100), ScreenText("$10.30", 200, 0), ScreenText("de tarifa Más Rápido", 200, 100),
            ScreenText("7 min", 300, 0), ScreenText("(1.7 km)", 300, 100), ScreenText("13 min (4.4 km)", 400), ScreenText("Aceptar", 500))
        assertEquals(1.7, assertNotNull(parse(nodes)).pickupKm)
        val grouped = ScreenText("$36.02\n$13.52 de tarifa base dinámica\n12 min (3.6 km)\n9 min (3 km)\nAceptar")
        assertEquals(decimal("36.02"), assertNotNull(parse(listOf(grouped))).fare)
    }
    @Test fun incompleteRowDoesNotBecomeZeroPickup() {
        val offer = assertNotNull(parse(card("$51.50", "$10.30 de tarifa Más Rápido", "", "13 min (4.4 km)")))
        assertNull(offer.pickupKm); assertNull(offer.totalKm); assertNull(offer.totalMinutes)
    }
    @Test fun unrelatedAmountOrThirdLegIsNotGuessed() {
        val nodes = card("$51.50", "$10.30 de tarifa Más Rápido", "7 min (1.7 km)", "13 min (4.4 km)")
        assertNull(parse(nodes + ScreenText("Otro monto $200", 800)))
        assertNull(parse(nodes + ScreenText("8 min (2 km)", 1200)))
    }
    @Test fun oldOrNonOfferCardDoesNotTrigger() {
        val nodes = card("$51.50", "$10.30 de tarifa Más Rápido", "7 min (1.7 km)", "13 min (4.4 km)")
        assertNull(parse(nodes.filterNot { it.text == "Aceptar" }))
        assertNull(parser.parse(Platform.UBER, Country.MX, nodes))
    }
    @Test fun metersAndHourDuration() {
        val offer = assertNotNull(parse(card("$151.50", "$10.30 de tarifa Más Rápido", "3 min (850 m)", "1 h 15 min (24,4 km)")))
        assertEquals(0.85, offer.pickupKm); assertEquals(75.0, offer.tripMinutes); assertEquals(24.4, offer.tripKm)
    }
}
