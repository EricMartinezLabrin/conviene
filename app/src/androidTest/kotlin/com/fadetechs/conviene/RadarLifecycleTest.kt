package com.fadetechs.conviene

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.fadetechs.conviene.core.*
import com.fadetechs.conviene.data.*
import com.fadetechs.conviene.service.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collect
import org.junit.Assert.*
import org.junit.Test

class RadarLifecycleTest {
    @Test fun simulationCanTransitionToStartingWithoutAnIdleStopAndInterruptsKeepTheSession() = runBlocking {
        require(android.os.Build.FINGERPRINT.contains("generic") || android.os.Build.MODEL.contains("sdk")) { "Use an isolated emulator" }
        val context=ApplicationProvider.getApplicationContext<Context>()
        val prefs=Preferences(context)
        prefs.bindAccount("radar-lifecycle-fixture",false)
        prefs.saveConfig(DriverConfig(energyPrice=decimal("24"),efficiency=12.0,maintenancePerKm=decimal("0.8"),
            yellowKm=decimal("6"),yellowHour=decimal("120"),greenKm=decimal("10"),greenHour=decimal("180"),dailyGoal=decimal("800")))
        val db=Room.inMemoryDatabaseBuilder(context,ConvieneDatabase::class.java).build()
        val radar=Radar(prefs,LedgerRepository(db,db.records()))
        val events=Channel<String?>(Channel.UNLIMITED)
        val observer=launch { radar.notificationTitle.collect { events.send(it) } }
        suspend fun next()=withTimeout(3000) { events.receive() }
        try {
            assertNull(next())
            radar.simulate()
            assertEquals("Conviene: simulación",next())
            assertTrue(radar.beginStart())
            assertFalse(radar.beginStart()) // Rapid taps cannot submit a second pending request.
            assertEquals("Conviene: iniciando",next())
            radar.clear() // Previously idle(false, empty) could stop the service here.
            yield()
            radar.active.value=true
            radar.starting.value=false
            assertEquals("Conviene: detector activo",next()) // No intermediate null/stop event.
            val accessibility=OfferAccessibilityService().also { it.radar=radar }
            accessibility.onInterrupt()
            assertTrue(radar.active.value)
            assertTrue(radar.ocrStatus.value.contains("temporalmente"))
            radar.stop("Accesibilidad desconectada")
            assertNull(next())
            assertFalse(radar.active.value)
            assertFalse(radar.starting.value)
            assertTrue(radar.evaluations.value.isEmpty())
            assertEquals("Accesibilidad desconectada",radar.message.value)
        } finally { observer.cancelAndJoin(); radar.stop();db.close() }
    }
}
