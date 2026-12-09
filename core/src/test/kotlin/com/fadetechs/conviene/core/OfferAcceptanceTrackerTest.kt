package com.fadetechs.conviene.core

import kotlin.test.*

class OfferAcceptanceTrackerTest {
    private fun card(id: String, top: Int, simulated: Boolean = false) = ScreenEvaluation(
        Profitability.evaluate(Offer(id=id,platform=Platform.DIDI,country=Country.MX,fare=decimal("76.90"),
            pickupKm=1.0,tripKm=9.0,pickupMinutes=2.0,tripMinutes=18.0,simulated=simulated),
            DriverConfig(energyPrice=decimal("24"),efficiency=12.0,maintenancePerKm=decimal("0.8"),
                yellowKm=decimal("6"),yellowHour=decimal("120"),greenKm=decimal("10"),greenHour=decimal("180"),dailyGoal=decimal("800"))),
        ScreenBounds(0,top,600,top+400)
    )

    @Test fun recognizesExplicitAcceptanceLabelsButNotNegotiationOrUnrelatedConsent() {
        listOf("Aceptar", " Aceptar\nviaje ", "Aceptar por $76.90", "Confirmar solicitud", "Accept ride").forEach {
            assertNotNull(offerAcceptanceText(listOf(it)), it)
        }
        listOf("Ofrecer $80", "Rechazar", "Me interesa", "Aceptar términos", "Confirmar pago", "Viaje aceptado").forEach {
            assertNull(offerAcceptanceText(listOf(it)), it)
        }
    }

    @Test fun selectsOnlyTheClickedCardAndRejectsAmbiguousOrMismatchedPrices() {
        val tracker=OfferAcceptanceTracker()
        tracker.observe("alice",listOf(card("one",100),card("two",600)),1000)
        assertEquals("two",tracker.capture(Platform.DIDI,ScreenBounds(10,700,200,740),"Aceptar $76.90",1001)?.evaluation?.offer?.id)
        assertNull(tracker.capture(Platform.DIDI,null,"Aceptar",1001))
        assertNull(tracker.capture(Platform.DIDI,ScreenBounds(10,700,200,740),"Aceptar $80.00",1001))
        assertNull(tracker.capture(Platform.UBER,ScreenBounds(10,700,200,740),"Aceptar",1001))
    }

    @Test fun snapshotExpiresAndClearsWithoutDependingOnTheOriginalOfferTimestamp() {
        val tracker=OfferAcceptanceTracker()
        tracker.observe("alice",listOf(card("one",100)),1000)
        assertEquals("alice",tracker.capture(Platform.DIDI,null,"Aceptar",6000)?.owner)
        assertNull(tracker.capture(Platform.DIDI,null,"Aceptar",6001))
        assertNull(tracker.capture(Platform.DIDI,null,"Aceptar",999))
        tracker.clear()
        assertNull(tracker.capture(Platform.DIDI,null,"Aceptar",1001))
    }

    @Test fun newScreenReplacesPreviousOffersAndNeverRecordsSimulation() {
        val tracker=OfferAcceptanceTracker()
        tracker.observe("alice",listOf(card("old",100)),1000)
        tracker.observe("bob",listOf(card("new",100)),1001)
        val captured=tracker.capture(Platform.DIDI,null,"Aceptar",1002)!!
        assertEquals("bob",captured.owner)
        assertEquals("new",captured.evaluation.offer.id)
        tracker.observe("bob",listOf(card("fake",100,true)),1003)
        assertNull(tracker.capture(Platform.DIDI,null,"Aceptar",1004))
    }
    @Test fun aLateClickRequiresTheExactOfferStillVisibleAndUsesFreshActionTime() {
        val tracker = OfferAcceptanceTracker()
        val screen = listOf(ScreenText("Pon Tu Precio"), ScreenText("$76.90"), ScreenText("2 min (1 km)"),
            ScreenText("18 min (9 km)"), ScreenText("Aceptar $76.90"))
        tracker.observe("alice", listOf(card("one", 100)), 1_000)
        assertNull(tracker.capture(Platform.DIDI, null, "Aceptar", 20_000))
        assertEquals(20_000L, tracker.capture(Platform.DIDI, null, "Aceptar", 20_000, screen)?.observedAt)
        assertNull(tracker.capture(Platform.DIDI, null, "Aceptar", 20_000, screen.map { it.copy(text = it.text.replace("76.90", "80.00")) }))
    }
    @Test fun anAssignedRideRecoversOnlyOneRecentNonRejectedOffer() {
        val tracker = OfferAcceptanceTracker()
        tracker.observe("alice", listOf(card("one", 100), card("two", 600)), 1_000)
        assertNull(tracker.captureAssignedDidiRide(2_000))
        tracker.remove("two")
        assertEquals("one", tracker.captureAssignedDidiRide(20_000)?.evaluation?.offer?.id)
        assertNull(tracker.captureAssignedDidiRide(31_001))
        tracker.remove("one")
        assertNull(tracker.captureAssignedDidiRide(2_000))
    }
}
