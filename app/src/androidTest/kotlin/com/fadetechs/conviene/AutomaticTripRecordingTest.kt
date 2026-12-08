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
            assertNull(trip.finalIncome)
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
}
