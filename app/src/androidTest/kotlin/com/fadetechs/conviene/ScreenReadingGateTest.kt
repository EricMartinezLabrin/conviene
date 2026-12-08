package com.fadetechs.conviene

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fadetechs.conviene.core.*
import com.fadetechs.conviene.data.*
import com.fadetechs.conviene.service.Radar
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Synthetic DiDi card (no passenger data): proves gating, not live-platform compatibility. */
@RunWith(AndroidJUnit4::class)
class ScreenReadingGateTest {
    @org.junit.Before fun bindFixtureAccount() {
        kotlinx.coroutines.runBlocking {
            com.fadetechs.conviene.data.Preferences(androidx.test.core.app.ApplicationProvider.getApplicationContext()).bindAccount("instrumentation-driver", false)
        }
    }
    private val didiCard = listOf(
        ScreenText("Más Rápido", 520), ScreenText("$51.50", 650), ScreenText("$10.30 de tarifa Más Rápido", 750),
        ScreenText("7 min (1.7 km)", 1000), ScreenText("13 min (4.4 km)", 1170), ScreenText("Aceptar", 1370))
    private val baseConfig = DriverConfig(energyPrice = decimal("20"), efficiency = 10.0, maintenancePerKm = decimal("1"),
        greenKm = decimal("6"), greenHour = decimal("180"), yellowKm = decimal("4"), yellowHour = decimal("100"),
        dailyGoal = decimal("1000"), configured = true)

    private fun withRadar(block: suspend (Preferences, Radar, LedgerRepository) -> Unit) = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = Preferences(context)
        prefs.bindAccount("screen-reading-gate-fixture",false)
        val previousConfig = prefs.config.first()
        val previousConsent = prefs.screenReadingConsent.first()
        val db = Room.inMemoryDatabaseBuilder(context, ConvieneDatabase::class.java).build()
        val ledger = LedgerRepository(db, db.records())
        val radar = Radar(prefs, ledger)
        try {
            prefs.setDevelopmentAccess(true)
            block(prefs, radar, ledger)
        } finally {
            radar.stop()
            prefs.setDevelopmentAccess(false)
            prefs.setScreenReadingConsent(previousConsent)
            if (previousConfig.configured) prefs.saveConfig(previousConfig)
            db.close()
        }
    }

    @Test fun disabledPlatformIsNotAnalyzedOrStored() = withRadar { prefs, radar, ledger ->
        prefs.setScreenReadingConsent(true)
        prefs.saveConfig(baseConfig.copy(enabled = setOf(Platform.UBER)))
        radar.active.value = true
        assertFalse(radar.permitsScreenReading(Platform.DIDI))
        radar.process(Platform.DIDI, didiCard)
        assertTrue(radar.evaluations.value.isEmpty())
        assertTrue(ledger.ledger.first().offers.isEmpty())

        // Positive control: the same synthetic card is analyzed once DiDi is enabled.
        prefs.saveConfig(baseConfig.copy(enabled = setOf(Platform.UBER, Platform.DIDI)))
        radar.process(Platform.DIDI, didiCard)
        assertEquals(1, radar.evaluations.value.size)
        assertEquals(decimal("51.50"), radar.evaluations.value.single().evaluation.offer.fare)
    }

    @Test fun missingOrRevokedConsentBlocksReading() = withRadar { prefs, radar, ledger ->
        prefs.saveConfig(baseConfig)
        prefs.setScreenReadingConsent(false)
        radar.active.value = true
        assertFalse(radar.permitsScreenReading())
        radar.process(Platform.DIDI, didiCard)
        assertTrue(radar.evaluations.value.isEmpty())

        prefs.setScreenReadingConsent(true)
        radar.process(Platform.DIDI, didiCard)
        assertEquals(1, radar.evaluations.value.size)

        prefs.setScreenReadingConsent(false)
        radar.clear()
        radar.process(Platform.DIDI, didiCard)
        assertTrue(radar.evaluations.value.isEmpty())
        assertEquals(1, ledger.ledger.first().offers.size)
    }
}
