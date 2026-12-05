package com.fadetechs.conviene

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.graphics.*
import android.os.Build
import android.view.accessibility.AccessibilityManager
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fadetechs.conviene.core.*
import com.fadetechs.conviene.data.*
import com.fadetechs.conviene.service.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScreenOcrTest {
    @org.junit.Before fun bindFixtureAccount() {
        kotlinx.coroutines.runBlocking {
            com.fadetechs.conviene.data.Preferences(androidx.test.core.app.ApplicationProvider.getApplicationContext()).bindAccount("instrumentation-driver", false)
        }
    }
    @Test fun installedServiceDeclaresScreenshotCapability() {
        if(Build.VERSION.SDK_INT < 30) return
        val context = ApplicationProvider.getApplicationContext<Context>()
        val info = context.getSystemService(AccessibilityManager::class.java).installedAccessibilityServiceList
            .first { it.resolveInfo.serviceInfo.packageName == context.packageName && it.resolveInfo.serviceInfo.name == OfferAccessibilityService::class.java.name }
        assertTrue(info.capabilities and AccessibilityServiceInfo.CAPABILITY_CAN_TAKE_SCREENSHOT != 0)
    }
    @Test fun realLocalOcrRecognizesBothCardsAndEvaluatesThem() = recognize(false)
    @Test fun realLocalOcrSeparatesExpressAndNegotiationWithExactTotals() = recognize(true)
    private fun recognize(express: Boolean) = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = Preferences(context)
        val previousConsent = prefs.screenReadingConsent.first()
        val db = Room.inMemoryDatabaseBuilder(context, ConvieneDatabase::class.java).build()
        val bitmap = Bitmap.createBitmap(1080, 2400, Bitmap.Config.ARGB_8888)
        try {
            prefs.saveConfig(DriverConfig(energyPrice = decimal("20"), efficiency = 10.0, maintenancePerKm = decimal("1"), greenKm = decimal("6"), greenHour = decimal("180"), yellowKm = decimal("4"), yellowHour = decimal("100"), dailyGoal = decimal("1000"), configured = true))
            prefs.setDevelopmentAccess(true)
            prefs.setScreenReadingConsent(true)
            val radar = Radar(prefs, LedgerRepository(db, db.records()))
            radar.active.value = true; radar.foregroundPackage.value = Platform.DIDI.packageName
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.BLACK)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 52f; typeface = Typeface.DEFAULT_BOLD }
            fun text(value: String, y: Float) { canvas.drawText(value, 60f, y, paint) }
            text("Centro de viajes", 130f)
            if(express) {
                text("Express", 350f); text("$164.04  $16.00", 470f)
                text("(10 min 4.1 km)", 620f); text("(30 min 17.9 km)", 700f); text("Tomar viaje", 800f)
            } else {
                text("Pon Tu Precio Nuevo", 350f); text("$72.55", 470f)
                text("(8 min 2.7 km)", 620f); text("(16 min 10.7 km)", 700f); text("Aceptar $72.55", 800f)
                text("$78.55  $81.55  $84.55", 890f)
            }
            text("Pon Tu Precio Nuevo", 1100f); text("$76.90", 1220f)
            text("(4 min 699 m)", 1380f); text("(20 min 8.8 km)", 1460f); text("Aceptar $76.90", 1560f)
            // A clean software-rendered emulator must first load and verify the bundled native OCR model.
            withTimeout(60_000) { ScreenOcr(radar).read(bitmap, Platform.DIDI, radar.screenRevision, emptyList(), "Prueba local") }
            val values = radar.evaluations.value
            assertEquals(2, values.size)
            assertEquals(listOf(decimal(if(express) "164.04" else "72.55"), decimal("76.90")), values.map { it.evaluation.offer.fare })
            if(express) {
                val first = values.first().evaluation
                assertEquals(22.0, first.offer.totalKm!!, 0.00001)
                assertEquals(40.0, first.offer.totalMinutes!!, 0.00001)
                assertEquals("7.46", first.offeredPerKm!!.money(Country.MX).toPlainString())
                assertEquals("246.06", first.offeredPerHour!!.money(Country.MX).toPlainString())
                // A sparse accessibility tree must not erase a held visual result.
                radar.overlayStableUntil = android.os.SystemClock.elapsedRealtime() + 3000
                delay(1700) // Past the old 1500 ms OCR/source arbitration window.
                radar.process(Platform.DIDI, emptyList())
                assertEquals(2, radar.evaluations.value.size)
                // Explicit unavailability still clears the recommendation immediately.
                radar.process(Platform.DIDI, listOf(ScreenText("Otro conductor aceptó el viaje")))
                assertTrue(radar.evaluations.value.isEmpty())
            }
            assertTrue(values.all { it.evaluation.level != Level.UNKNOWN && it.cardBounds != null })
            assertTrue(radar.ocrStatus.value.contains("líneas leídas"))
            radar.stop()
        } finally { bitmap.recycle(); prefs.setDevelopmentAccess(false); prefs.setScreenReadingConsent(previousConsent); db.close() }
    }
}
