package com.fadetechs.conviene.core

import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlin.test.*

class DidiTripLifecycleTest {
    private fun nodes(vararg text: String) = text.mapIndexed { i, value -> ScreenText(value, i * 50, 0, right = 600, bottom = i * 50 + 35) }
    private fun read(vararg text: String) = DidiTripLifecycle.read(nodes(*text), Country.MX)
    private fun trip() = Trip(id = "ride", evaluation = Evaluation(Offer(id = "offer", platform = Platform.DIDI,
        country = Country.MX, fare = decimal("84.00"), pickupKm = 1.0, tripKm = 9.0, pickupMinutes = 2.0, tripMinutes = 18.0, timestamp = 1_000),
        DriverConfig(), Level.HIGH), shiftId = "shift", automaticTracking = AutomaticTripTracking(1_000))
    private fun review() = requireNotNull(read("Recibir del pasajero", "$84.00", "Tarifa del viaje $84.00",
        "Descuento del pasajero $0.00", "Cargos $0.00", "Tus ganancias $55.80", "¿Recibiste el pago de este viaje?", "Pago recibido"))
    private fun confirmation(amount: String = "$84.00") = requireNotNull(read("Confirma que el monto en efectivo que recibiste es de", amount, "Confirmar"))
    private fun rating() = requireNotNull(read("¿Cómo estuvo tu viaje con Pasajero de prueba?", "Tus comentarios ayudarán a otros conductores.", "Omitir"))

    @Test fun recognizesPickupForBothPaymentMethodsAndDoesNotTreatWaitingOrPinAsCompletion() {
        for(payment in listOf("Pago con tarjeta", "Pago en efectivo")) {
            assertEquals(DidiTripStage.PICKUP, read("Llegué por el pasajero", payment)?.stage)
        }
        assertEquals(DidiTripStage.WAITING, read("Esperando al pasajero", "Iniciar viaje con PIN")?.stage)
        assertEquals(DidiTripStage.PIN, read("Ingresa el PIN de Pasajero", "Los pasajeros pueden consultar el código PIN")?.stage)
        assertEquals(DidiTripStage.IN_PROGRESS, read("El viaje se grabará automáticamente al iniciar.", "¡Vamos!")?.stage)
        assertEquals(DidiTripStage.IN_PROGRESS, read("Pago en efectivo", "Recibir efectivo")?.stage)
        for(stage in listOf(DidiTripStage.PICKUP, DidiTripStage.WAITING, DidiTripStage.PIN)) {
            assertEquals(trip(), DidiTripLifecycle.advance(trip(), DidiTripScreen(stage), 2_000))
        }
    }

    @Test fun separatelyReadsCashCollectedAndDriverEarningsIncludingTwoColumnOcr() {
        assertEquals(decimal("84.00"), review().cashToCollect)
        assertEquals(decimal("55.80"), review().driverIncome)
        val values = nodes("Recibir del pasajero $84.00", "¿Recibiste el pago de este viaje?", "Pago recibido") + listOf(
            ScreenText("Tus ganancias", 500, 20, right = 250, bottom = 540),
            ScreenText("$55.80", 500, 450, right = 590, bottom = 540))
        assertEquals(decimal("55.80"), DidiTripLifecycle.read(values, Country.MX)?.driverIncome)
        assertEquals(decimal("84.00"), confirmation().cashToCollect)
        val wrapped = nodes("Confirma que el monto en", "efectivo que recibiste es de", "$84.00", "Confirmar")
        assertEquals(decimal("84.00"), DidiTripLifecycle.read(wrapped, Country.MX)?.cashToCollect)
    }

    @Test fun onlyCompletesAfterReviewMatchingCashConfirmationAndRatingUsingTheAcceptedOffer() {
        var current = DidiTripLifecycle.advance(trip(), DidiTripScreen(DidiTripStage.IN_PROGRESS), 2_000)
        assertEquals(TripStatus.ACTIVE, current.status)
        assertNull(current.startedAt)
        current = DidiTripLifecycle.advance(current, review(), 3_000)
        assertNull(current.finalIncome)
        assertEquals(TripStatus.ACTIVE, DidiTripLifecycle.advance(current, rating(), 3_100).status)
        current = DidiTripLifecycle.advance(current, confirmation(), 4_000)
        assertNull(current.finalIncome)
        // The financial/progress proof survives a process restart without storing screen contents.
        current = Json.decodeFromString<Trip>(Json.encodeToString(current))
        current = DidiTripLifecycle.advance(current, rating(), 5_000)
        assertEquals(TripStatus.COMPLETED, current.status)
        assertEquals(decimal("84.00"), current.finalIncome)
        assertEquals(5_000L, current.finishedAt)
        assertEquals("shift", current.shiftId)
        assertEquals(current, DidiTripLifecycle.advance(current, rating(), 6_000))
        assertEquals(decimal("84.00"), Finance.summarize(listOf(current), emptyList(), emptyList()).income)
    }

    @Test fun missingOrConflictingDriverEarningsDoNotBlockTheOriginalOfferAmount() {
        val missing = requireNotNull(read("Recibir del pasajero $84.00", "Tus ganancias", "¿Recibiste el pago de este viaje?", "Pago recibido"))
        assertNull(missing.driverIncome)
        val accepted = trip().let { it.copy(evaluation = it.evaluation.copy(offer = it.evaluation.offer.copy(fare = decimal("97.30")))) }
        val reviewed = DidiTripLifecycle.advance(accepted, missing, 3_000)
        val confirmed = DidiTripLifecycle.advance(reviewed, confirmation(), 4_000)
        assertEquals(decimal("97.30"), DidiTripLifecycle.advance(confirmed, rating(), 5_000).finalIncome)
        val conflicting = nodes("Recibir del pasajero $84.00", "Tus ganancias $55.80", "Tus ganancias $60.00", "¿Recibiste el pago de este viaje?", "Pago recibido")
        assertNull(DidiTripLifecycle.read(conflicting, Country.MX)?.driverIncome)
        assertEquals(trip(), DidiTripLifecycle.advance(trip(), rating(), 3_000))
        assertNull(read("Pago recibido", "$84.00"))
        assertNull(read("Confirma tu cuenta", "$84.00", "Confirmar"))
    }

    @Test fun cancellingOrChangingTheCashConfirmationInvalidatesCompletionAndStaleProofExpires() {
        val reviewed = DidiTripLifecycle.advance(trip(), review(), 3_000)
        assertEquals(reviewed, DidiTripLifecycle.advance(reviewed, confirmation("$90.00"), 4_000))
        assertEquals(reviewed, DidiTripLifecycle.advance(reviewed, confirmation(), 123_001))
        val confirmed = DidiTripLifecycle.advance(reviewed, confirmation(), 4_000)
        assertEquals(confirmed, DidiTripLifecycle.advance(confirmed, rating(), 124_001))
        val backedOut = DidiTripLifecycle.advance(confirmed, review(), 4_500)
        assertNull(backedOut.automaticTracking?.confirmationObservedAt)
        assertEquals(backedOut, DidiTripLifecycle.advance(backedOut, rating(), 5_000))
    }

    @Test fun manualCompletedCancelledSimulatedAndOtherPlatformTripsStayUntouched() {
        for(value in listOf(trip().copy(automaticTracking = null), trip().copy(status = TripStatus.CANCELLED),
            trip().copy(status = TripStatus.COMPLETED, finalIncome = decimal("90.00")),
            trip().let { it.copy(evaluation = it.evaluation.copy(offer = it.evaluation.offer.copy(simulated = true))) },
            trip().let { it.copy(evaluation = it.evaluation.copy(offer = it.evaluation.offer.copy(platform = Platform.UBER))) })) {
            assertEquals(value, DidiTripLifecycle.advance(value, review(), 3_000))
        }
        val legacy = Json.decodeFromString<Trip>("""{"evaluation":${Json.encodeToString(trip().evaluation)}}""")
        assertNull(legacy.automaticTracking)
    }

    @Test fun cardFinishThenRatingCompletesWithoutInventingAnIncomeOrTreatingNavigationToastAsCancellation() {
        val finish = requireNotNull(read("OK, viaje cancelado", "Pago con tarjeta", "Finalizar viaje"))
        assertEquals(DidiTripStage.CARD_FINISH, finish.stage)
        val nearDestination = DidiTripLifecycle.advance(trip(), finish, 2_000)
        assertEquals(TripStatus.ACTIVE, nearDestination.status)
        assertNull(nearDestination.finishedAt)
        assertNull(nearDestination.finalIncome)
        val restored = Json.decodeFromString<Trip>(Json.encodeToString(nearDestination))
        val completed = DidiTripLifecycle.advance(restored, rating(), 3_000)
        assertEquals(TripStatus.COMPLETED, completed.status)
        assertEquals(3_000L, completed.finishedAt)
        assertTrue(completed.hasVerifiedCardCompletion)
        assertFalse(completed.awaitingIncome)
        assertTrue(completed.incomeConfirmed)
        assertEquals(decimal("84.00"), completed.finalIncome)
        assertEquals(completed, DidiTripLifecycle.advance(completed, rating(), 4_000))
        assertNull(read("OK, viaje cancelado"))
        assertNull(read("Pago con tarjeta"))
        assertNull(read("Finalizar viaje"))
    }

    @Test fun expiredCardProofAndSwitchingPaymentFlowCannotCompleteAnUnrelatedTrip() {
        val finish = requireNotNull(read("Pago con tarjeta", "Finalizar viaje"))
        val card = DidiTripLifecycle.advance(trip(), finish, 2_000)
        assertEquals(card, DidiTripLifecycle.advance(card, rating(), 122_001))
        val cashReview = DidiTripLifecycle.advance(card, review(), 3_000)
        assertNull(cashReview.automaticTracking?.cardFinishObservedAt)
        assertEquals(cashReview, DidiTripLifecycle.advance(cashReview, rating(), 3_500))
        val cashConfirmed = DidiTripLifecycle.advance(cashReview, confirmation(), 4_000)
        val switchedToCard = DidiTripLifecycle.advance(cashConfirmed, finish, 5_000)
        assertNull(switchedToCard.automaticTracking?.driverIncome)
        assertEquals(decimal("84.00"), DidiTripLifecycle.advance(switchedToCard, rating(), 6_000).finalIncome)
        val returnedToPickup = DidiTripLifecycle.advance(card, DidiTripScreen(DidiTripStage.PICKUP), 3_000)
        assertEquals(returnedToPickup, DidiTripLifecycle.advance(returnedToPickup, rating(), 4_000))
    }

    @Test fun automaticRecordsAlwaysReportTheOfferEvenWhenOlderPayoutDataIsDifferentOrMissing() {
        val offered = trip().let { it.copy(evaluation = it.evaluation.copy(energyCost = decimal("10"), maintenanceCost = decimal("5"))) }
        val pending = DidiTripLifecycle.advance(DidiTripLifecycle.advance(offered,
            requireNotNull(read("Pago con tarjeta", "Finalizar viaje")), 2_000), rating(), 3_000)
        val report = Finance.summarize(listOf(pending), emptyList(), emptyList())
        assertEquals(1, report.completedTrips)
        assertEquals(0, report.pendingIncomeTrips)
        assertEquals(10.0, report.totalKm)
        assertEquals(decimal("84.00"), report.income)
        assertEquals(decimal("15"), report.estimatedCosts)
        assertEquals(decimal("69.00"), report.estimatedNet)
        assertNotNull(report.perKm)
        assertNotNull(report.perHour)
        for(oldAmount in listOf(null, decimal("55.80"))) {
            val legacy = pending.copy(finalIncome = oldAmount)
            assertEquals(decimal("84.00"), legacy.recordedIncome)
            assertFalse(legacy.awaitingIncome)
            assertEquals(decimal("84.00"), Finance.summarize(listOf(legacy), emptyList(), emptyList()).income)
        }
        val manual = pending.copy(automaticTracking = null, finalIncome = decimal("55.80"))
        assertEquals(decimal("55.80"), Finance.summarize(listOf(manual), emptyList(), emptyList()).income)
    }
}
