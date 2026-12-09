package com.fadetechs.conviene

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.fadetechs.conviene.core.*
import com.fadetechs.conviene.data.*
import com.fadetechs.conviene.service.Radar
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class AutomaticTripRecordingTest {
    private suspend fun fixture(block: suspend (Preferences,LedgerRepository,Radar)->Unit) {
        require(android.os.Build.FINGERPRINT.contains("generic") || android.os.Build.MODEL.contains("sdk")) { "Use an isolated emulator" }
        val context=ApplicationProvider.getApplicationContext<Context>()
        val prefs=Preferences(context)
        prefs.bindAccount("automatic-trip-fixture",false)
        prefs.saveConfig(DriverConfig(energyPrice=decimal("24"),efficiency=12.0,maintenancePerKm=decimal("0.8"),
            yellowKm=decimal("6"),yellowHour=decimal("120"),greenKm=decimal("10"),greenHour=decimal("180"),dailyGoal=decimal("800")))
        prefs.setDevelopmentAccess(true)
        prefs.setScreenReadingConsent(true)
        val db=Room.inMemoryDatabaseBuilder(context,ConvieneDatabase::class.java).build()
        val ledger=LedgerRepository(db,db.records(),prefs)
        val radar=Radar(prefs,ledger).also { it.active.value=true }
        try { block(prefs,ledger,radar) }
        finally { radar.stop();prefs.setDevelopmentAccess(false);prefs.setScreenReadingConsent(false);db.close() }
    }

    private fun screen():List<ScreenText> {
        fun row(text:String,top:Int)=ScreenText(text,top,40,right=640,bottom=top+35)
        return listOf(row("Pon Tu Precio",450),row("$76.90",550),row("3 min (692 m)",910),
            row("20 min (8.8 km)",1080),row("Aceptar $76.90",1270))
    }

    @Test fun clickedOfferSurvivesWindowTransitionAndIsSavedOnceInItsShiftWithoutInventingIncome()=runBlocking {
        fixture { _,ledger,radar ->
            val shift=ledger.toggleShift()
            radar.process(Platform.DIDI,screen())
            radar.screenChanged() // Android can deliver the new window before the click event.
            assertTrue(radar.evaluations.value.isEmpty())
            val click=ScreenBounds(40,1270,640,1305)
            val accepted=requireNotNull(radar.captureAcceptance(Platform.DIDI,click,"Aceptar viaje"))
            radar.recordAcceptance(accepted)
            radar.recordAcceptance(accepted)
            val trip=ledger.ledger.first().trips.single()
            assertEquals(shift.id,trip.shiftId)
            assertEquals(TripStatus.PENDING,trip.status)
            assertEquals(decimal("76.90"), trip.finalIncome)
            assertEquals(decimal("76.90"),trip.evaluation.offer.fare)
            assertEquals(0,Finance.summarize(listOf(trip),emptyList(),emptyList()).income.signum())
            ledger.trip(trip.copy(status=TripStatus.COMPLETED,finalIncome=decimal("80")))
            radar.recordAcceptance(accepted)
            assertEquals(TripStatus.COMPLETED,ledger.ledger.first().trips.single().status)
        }
    }

    @Test fun revokingConsentOrChangingAccountPreventsTheCapturedClickFromBeingStored()=runBlocking {
        fixture { prefs,ledger,radar ->
            radar.process(Platform.DIDI,screen())
            val accepted=requireNotNull(radar.captureAcceptance(Platform.DIDI,null,"Aceptar"))
            prefs.setScreenReadingConsent(false)
            radar.recordAcceptance(accepted)
            assertTrue(ledger.ledger.first().trips.isEmpty())
            val config=prefs.config.first()
            prefs.bindAccount("different-trip-fixture",false)
            prefs.saveConfig(config);prefs.setScreenReadingConsent(true);prefs.setDevelopmentAccess(true)
            radar.recordAcceptance(accepted)
            assertTrue(ledger.ledger.first().trips.isEmpty())
        }
    }

    private fun text(vararg values: String) = values.mapIndexed { index, value ->
        ScreenText(value, index * 60, 20, right = 650, bottom = index * 60 + 40)
    }
    private fun pickup() = text("Llegué por el pasajero", "Pago en efectivo", "Pasajero de prueba")
    private fun review() = text("Recibir del pasajero $84.00", "Tus ganancias $55.80",
        "¿Recibiste el pago de este viaje?", "Pago recibido")
    private fun confirm() = text("Confirma que el monto en efectivo que recibiste es de $84.00", "Confirmar")
    private fun rating() = text("¿Cómo estuvo tu viaje con Pasajero de prueba?", "Tus comentarios ayudarán a otros conductores.", "Omitir")

    @Test fun assignedRideRecoversMissingClickAndCashConfirmationCompletesOnlyThatShiftTripAcrossRestart() = runBlocking {
        fixture { prefs, ledger, radar ->
            val shift = ledger.toggleShift()
            radar.process(Platform.DIDI, screen())
            val offerId = radar.evaluations.value.single().evaluation.offer.id
            radar.clearVisibleOffers() // A system/navigation window can precede the pickup screen.
            radar.process(Platform.DIDI, pickup())
            var trip = ledger.ledger.first().trips.single()
            assertEquals(offerId, trip.id)
            assertEquals(shift.id, trip.shiftId)
            assertNotNull(trip.automaticTracking)
            assertTrue(radar.evaluations.value.isEmpty())
            assertEquals(TripStatus.PENDING, trip.status)
            radar.process(Platform.DIDI, text("Pago en efectivo", "Recibir efectivo"))
            trip = ledger.ledger.first().trips.single()
            assertEquals(TripStatus.ACTIVE, trip.status)
            assertNull(trip.startedAt) // Seeing a route is not proof of its exact start time.
            radar.process(Platform.DIDI, review())
            assertEquals(decimal("76.90"), ledger.ledger.first().trips.single().finalIncome)
            radar.process(Platform.DIDI, confirm())
            assertEquals(TripStatus.ACTIVE, ledger.ledger.first().trips.single().status)
            val restarted = Radar(prefs, ledger).also { it.active.value = true }
            try {
                restarted.process(Platform.DIDI, rating())
                restarted.process(Platform.DIDI, rating())
                trip = ledger.ledger.first().trips.single()
                assertEquals(TripStatus.COMPLETED, trip.status)
                assertEquals(decimal("76.90"), trip.finalIncome)
                assertNotNull(trip.finishedAt)
                assertEquals(shift.id, trip.shiftId)
                assertEquals(decimal("76.90"), Finance.summarize(listOf(trip), emptyList(), emptyList()).income)
            } finally { restarted.stop() }
        }
    }

    @Test fun rejectedUnavailableAndExpiredOffersDisappearWithoutBecomingTripsOrReturningAsAlerts() = runBlocking {
        fixture { prefs, ledger, radar ->
            val instrumentation = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            instrumentation.uiAutomation.executeShellCommand("pm grant com.fadetechs.conviene android.permission.POST_NOTIFICATIONS").use {
                android.os.ParcelFileDescriptor.AutoCloseInputStream(it).use { input -> input.readBytes() }
            }
            val context = ApplicationProvider.getApplicationContext<Context>()
            val alerts = com.fadetechs.conviene.service.OfferNotifications(context, radar)
            val manager = context.getSystemService(android.app.NotificationManager::class.java)
            val owner = prefs.owner.first()
            fun updateAlerts() = alerts.update(radar.evaluations.value.map { it.evaluation }, owner, true)
            try {
                radar.process(Platform.DIDI, screen())
                val id = radar.evaluations.value.single().evaluation.offer.id
                updateAlerts()
                kotlinx.coroutines.withTimeout(5_000) {
                    while(manager.activeNotifications.none { it.tag == "conviene-offer:$id" }) kotlinx.coroutines.delay(25)
                }
                assertTrue(manager.activeNotifications.any { it.tag == "conviene-offer:$id" })
                radar.rejectOffer(Platform.DIDI, ScreenBounds(660, 450, 700, 500)) // Close is outside the card.
                updateAlerts()
                assertTrue(radar.evaluations.value.isEmpty())
                kotlinx.coroutines.withTimeout(5_000) {
                    while(manager.activeNotifications.any { it.tag == "conviene-offer:$id" }) kotlinx.coroutines.delay(25)
                }
                assertFalse(manager.activeNotifications.any { it.tag == "conviene-offer:$id" })
                radar.process(Platform.DIDI, screen())
                assertTrue(radar.evaluations.value.isEmpty())
                radar.process(Platform.DIDI, pickup())
                assertTrue(ledger.ledger.first().trips.isEmpty())
                radar.clear()
                radar.process(Platform.DIDI, screen())
                radar.overlayStableUntil = android.os.SystemClock.elapsedRealtime() + 60_000
                radar.process(Platform.DIDI, text("Otro conductor aceptó"))
                assertTrue(radar.evaluations.value.isEmpty())
                radar.process(Platform.DIDI, screen())
                val at = radar.evaluations.value.single().evaluation.offer.timestamp
                radar.expireOffers(at + 60_001)
                assertTrue(radar.evaluations.value.isEmpty())
            } finally { alerts.clear() }
        }
    }

    @Test fun multipleAutomaticCandidatesAndManualOrOldTripsCannotReceiveAnotherRidesIncome() = runBlocking {
        fixture { _, ledger, radar ->
            ledger.toggleShift()
            radar.process(Platform.DIDI, screen())
            val value = radar.evaluations.value.single().evaluation
            ledger.pending(value) // Existing/manual pending records are not enrolled automatically.
            radar.process(Platform.DIDI, review()); radar.process(Platform.DIDI, confirm()); radar.process(Platform.DIDI, rating())
            assertNull(ledger.ledger.first().trips.single().finalIncome)
            ledger.pending(value.copy(offer = value.offer.copy(id = "auto-one")), automatic = true)
            ledger.pending(value.copy(offer = value.offer.copy(id = "auto-two")), automatic = true)
            radar.process(Platform.DIDI, review()); radar.process(Platform.DIDI, confirm()); radar.process(Platform.DIDI, rating())
            assertTrue(ledger.ledger.first().trips.all { it.status == TripStatus.PENDING &&
                (if(it.automaticTracking == null) it.finalIncome == null else it.finalIncome == decimal("76.90")) })
        }
    }

    @Test fun withdrawnConsentPreventsCompletionEvenWithPersistedCashEvidence() = runBlocking {
        fixture { prefs, ledger, radar ->
            ledger.toggleShift()
            radar.process(Platform.DIDI, screen())
            radar.recordAcceptance(requireNotNull(radar.captureAcceptance(Platform.DIDI, null, "Aceptar")))
            radar.process(Platform.DIDI, review()); radar.process(Platform.DIDI, confirm())
            prefs.setScreenReadingConsent(false)
            radar.process(Platform.DIDI, rating())
            assertEquals(TripStatus.PENDING, ledger.ledger.first().trips.single().status)
            assertEquals(decimal("76.90"), ledger.ledger.first().trips.single().finalIncome)
            assertEquals(0, Finance.summarize(ledger.ledger.first().trips, emptyList(), emptyList()).income.signum())
        }
    }

    @Test fun cashAndCardPaymentFlowsPassThroughLocalOcrWithoutInventingMissingEarnings() = runBlocking {
        fixture { _, ledger, radar ->
            ledger.toggleShift()
            radar.process(Platform.DIDI, screen())
            radar.recordAcceptance(requireNotNull(radar.captureAcceptance(Platform.DIDI, null, "Aceptar")))
            radar.foregroundPackage.value = Platform.DIDI.packageName
            val ocr = com.fadetechs.conviene.service.ScreenOcr(radar)
            suspend fun image(vararg rows: Triple<String, Float, Float>) {
                val bitmap = android.graphics.Bitmap.createBitmap(720, 1600, android.graphics.Bitmap.Config.ARGB_8888)
                val canvas = android.graphics.Canvas(bitmap)
                canvas.drawColor(android.graphics.Color.BLACK)
                val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.WHITE; textSize = 32f; typeface = android.graphics.Typeface.DEFAULT
                }
                rows.forEach { (text, x, y) -> canvas.drawText(text, x, y, paint) }
                try { kotlinx.coroutines.withTimeout(60_000) { ocr.read(bitmap, Platform.DIDI, radar.screenRevision, emptyList(), "Prueba anónima de cobro") } }
                finally { bitmap.recycle() }
            }
            image(Triple("Recibir del pasajero", 40f, 200f), Triple("$84.00", 260f, 310f),
                Triple("Tus ganancias", 40f, 600f), Triple("$55.80", 520f, 600f),
                Triple("¿Recibiste el pago de este viaje?", 40f, 1200f), Triple("Pago recibido", 250f, 1350f))
            assertEquals(decimal("55.80"), ledger.ledger.first().trips.single().automaticTracking?.driverIncome)
            image(Triple("Confirma que el monto en", 100f, 700f), Triple("efectivo que recibiste es de", 100f, 750f),
                Triple("$84.00", 250f, 900f), Triple("Confirmar", 270f, 1350f))
            assertNotNull(ledger.ledger.first().trips.single().automaticTracking?.confirmationObservedAt)
            image(Triple("¿Cómo estuvo tu viaje con", 100f, 900f), Triple("Pasajero de prueba?", 100f, 950f),
                Triple("Tus comentarios ayudarán", 100f, 1100f), Triple("a otros conductores.", 100f, 1150f), Triple("Omitir", 280f, 1450f))
            val completed = ledger.ledger.first().trips.single()
            assertEquals(TripStatus.COMPLETED, completed.status)
            assertEquals(decimal("76.90"), completed.finalIncome)
            radar.clear()
            radar.process(Platform.DIDI, screen())
            radar.recordAcceptance(requireNotNull(radar.captureAcceptance(Platform.DIDI, null, "Aceptar")))
            image(Triple("OK, viaje cancelado", 180f, 500f), Triple("Pago con tarjeta", 100f, 1200f), Triple("Finalizar viaje", 200f, 1400f))
            assertEquals(1, ledger.ledger.first().trips.count { it.status == TripStatus.ACTIVE })
            image(Triple("¿Cómo estuvo tu viaje con", 100f, 900f), Triple("Pasajero de prueba?", 100f, 950f),
                Triple("Tus comentarios ayudarán", 100f, 1100f), Triple("a otros conductores.", 100f, 1150f), Triple("Omitir", 280f, 1450f))
            val allTrips = ledger.ledger.first().trips
            assertEquals(2, allTrips.size)
            assertEquals(1, allTrips.count { it.incomeConfirmed && it.hasVerifiedCardCompletion })
            assertEquals(decimal("153.80"), Finance.summarize(allTrips, emptyList(), emptyList()).income)
        }
    }

    @Test fun cardTripKeepsTheAcceptedFareEvenIfAnotherFinalAmountIsSubmitted() = runBlocking {
        fixture { prefs, ledger, radar ->
            val shift = ledger.toggleShift()
            radar.process(Platform.DIDI, screen())
            radar.recordAcceptance(requireNotNull(radar.captureAcceptance(Platform.DIDI, null, "Aceptar")))
            radar.process(Platform.DIDI, text("OK, viaje cancelado", "Pago con tarjeta", "Finalizar viaje"))
            val awaitingFinish = ledger.ledger.first().trips.single()
            assertEquals(TripStatus.ACTIVE, awaitingFinish.status)
            assertNull(awaitingFinish.finishedAt)
            val restarted = Radar(prefs, ledger).also { it.active.value = true }
            try {
                restarted.process(Platform.DIDI, rating())
                restarted.process(Platform.DIDI, rating())
                val completed = ledger.ledger.first().trips.single()
                assertEquals(TripStatus.COMPLETED, completed.status)
                assertEquals(shift.id, completed.shiftId)
                assertNotNull(completed.finishedAt)
                assertEquals(decimal("76.90"), completed.finalIncome)
                assertFalse(completed.awaitingIncome)
                assertTrue(restarted.message.value.contains("ingreso final registrado"))
                assertEquals(0, Finance.summarize(listOf(completed), emptyList(), emptyList()).pendingIncomeTrips)
                ledger.trip(completed.copy(finalIncome = decimal("65.40")))
                val report = Finance.summarize(ledger.ledger.first().trips, emptyList(), emptyList())
                assertEquals(0, report.pendingIncomeTrips)
                assertEquals(decimal("76.90"), report.income)
                assertEquals(decimal("76.90"), ledger.ledger.first().trips.single().finalIncome)
                assertTrue(runCatching { ledger.trip(awaitingFinish.copy(status = TripStatus.COMPLETED,
                    automaticTracking = null, finalIncome = null)) }.isFailure)
            } finally { restarted.stop() }
        }
    }
}
