package com.fadetechs.conviene

import android.content.Context
import android.graphics.*
import android.widget.ImageView
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.fadetechs.conviene.core.*
import com.fadetechs.conviene.data.*
import com.fadetechs.conviene.service.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class UberOcrOverlayTest {
    @org.junit.Before fun bindFixtureAccount() {
        kotlinx.coroutines.runBlocking {
            com.fadetechs.conviene.data.Preferences(androidx.test.core.app.ApplicationProvider.getApplicationContext()).bindAccount("instrumentation-driver", false)
        }
    }
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun uberRadarAndNormalCardsPassThroughRealOcrAndDisplayTheirOwnEvaluation() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.uiAutomation.executeShellCommand("appops set com.fadetechs.conviene SYSTEM_ALERT_WINDOW allow").use { descriptor ->
            android.os.ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { it.readBytes() }
        }
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = Preferences(context)
        val previousConsent = prefs.screenReadingConsent.first()
        val db = Room.inMemoryDatabaseBuilder(context, ConvieneDatabase::class.java).build()
        val ledger = LedgerRepository(db, db.records())
        val radar = Radar(prefs, ledger)
        val overlay = OverlayController(context, prefs, radar, ledger)
        val reader = ScreenOcr(radar)
        val device = UiDevice.getInstance(instrumentation)
        val config = DriverConfig(energyPrice = decimal("20"), efficiency = 10.0,
            maintenancePerKm = decimal("1"), greenKm = decimal("8"), greenHour = decimal("140"),
            yellowKm = decimal("6"), yellowHour = decimal("100"), dailyGoal = decimal("1000"),
            enabled = setOf(Platform.UBER), configured = true)
        data class Sample(val fare: String, val rate: String, val pickup: String, val trip: String, val total: String, val hour: String, val level: Level, val action: String = "Me interesa")
        val samples = listOf(
            Sample("53.73", "5.54", "15 min (5.4 km)", "12 min (4.3 km)", "9.7 km · 27 min", "119.40", Level.LOW),
            Sample("58.70", "5.59", "14 min (5.7 km)", "14 min (4.8 km)", "10.5 km · 28 min", "125.79", Level.LOW),
            Sample("45.50", "9.10", "6 min (1.6 km)", "10 min (3.4 km)", "5.0 km · 16 min", "170.63", Level.HIGH),
            Sample("60.23", "5.53", "15 min (5.2 km)", "16 min (5.7 km)", "10.9 km · 31 min", "116.57", Level.LOW),
            Sample("59.38", "8.48", "3 min (0.6 km)", "17 min (6.4 km)", "7.0 km · 20 min", "178.14", Level.HIGH, "Aceptar"))
        try {
            prefs.saveConfig(config); prefs.setDevelopmentAccess(true); prefs.setScreenReadingConsent(true)
            radar.active.value = true; radar.foregroundPackage.value = Platform.UBER.packageName
            val idle = Bitmap.createBitmap(1080, 2400, Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(idle).apply { drawColor(0xffdfe8f2.toInt()) }
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 54f }
                listOf("$0.00", "$6.00", "1-5 min", "1-3 min", "1-7 min", "Estás conectado", "Socio de la App", "Preferencias de solicitudes").forEachIndexed { index, label ->
                    canvas.drawText(label, 90f, 200f + index * 240f, paint)
                }
                withTimeout(60_000) { reader.read(idle, Platform.UBER, radar.screenRevision, emptyList(), "Prueba mapa Uber") }
                assertTrue("Surge amounts on an idle map must not become offers", radar.evaluations.value.isEmpty())
                withContext(Dispatchers.Main) { overlay.show(radar.evaluations.value) }
                assertFalse(device.hasObject(By.descStartsWith("Evaluación de oferta")))
                assertFalse(device.hasObject(By.textContains("Datos incompletos · Uber")))
            } finally { idle.recycle() }
            for((index, s) in samples.withIndex()) {
                // Match the white-card/black-text contrast of the supplied images, without real addresses.
                val bitmap = Bitmap.createBitmap(1080, 2400, Bitmap.Config.ARGB_8888)
                val image = ImageView(compose.activity)
                try {
                    val canvas = Canvas(bitmap)
                    canvas.drawColor(0xffdae8f2.toInt())
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
                    fun text(value: String, x: Float, y: Float, size: Float, color: Int = Color.BLACK, bold: Boolean = false) {
                        paint.color = color; paint.textSize = size; paint.typeface = if(bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                        canvas.drawText(value, x, y, paint)
                    }
                    paint.color = Color.WHITE; canvas.drawRoundRect(30f, 750f, 1050f, 2000f, 35f, 35f, paint)
                    // Explicit OCR evidence of dismissal; a low verdict must stay clear of it.
                    text("Cerrar", 850f, 680f, 44f)
                    if(index == 0) text("Radar de solicitud de viaje", 30f, 160f, 56f)
                    paint.color = Color.BLACK; canvas.drawRoundRect(80f, 790f, 360f, 885f, 15f, 15f, paint)
                    text("UberX", 110f, 856f, 54f, Color.WHITE)
                    text("$${s.fare}", 80f, 1040f, 110f, bold = true)
                    text("$${s.rate}/km est.", 80f, 1160f, 58f, Color.DKGRAY)
                    text("4.91 (187)", 80f, 1270f, 48f)
                    text(s.pickup, 100f, 1410f, 52f); text("Origen de prueba", 100f, 1480f, 45f, Color.DKGRAY)
                    text(s.trip, 100f, 1590f, 52f); text("Destino de prueba", 100f, 1660f, 45f, Color.DKGRAY)
                    paint.color = Color.BLACK; canvas.drawRoundRect(80f, 1800f, 1000f, 1920f, 20f, 20f, paint)
                    text(s.action, 340f, 1880f, 54f, Color.WHITE)
                    withContext(Dispatchers.Main) { image.setImageBitmap(bitmap); compose.activity.setContentView(image) }
                    withTimeout(60_000) { reader.read(bitmap, Platform.UBER, radar.screenRevision, emptyList(), "Prueba Uber") }
                    val values = radar.evaluations.value
                    assertEquals(1, values.size)
                    val value = values.single().evaluation
                    assertEquals(decimal(s.fare), value.offer.fare)
                    assertEquals(s.level, value.level)
                    assertNotNull(values.single().cardBounds)
                    withContext(Dispatchers.Main) { overlay.show(values) }
                    assertTrue(device.wait(Until.hasObject(By.desc("Evaluación de oferta ${s.fare}")), 5000))
                    assertTrue(device.hasObject(By.text("$${s.rate}/km  |  $${s.hour}/h")))
                    assertTrue(device.hasObject(By.text("Total: ${s.total}")))
                    assertTrue(device.hasObject(By.text("${s.level.label()} · $${s.fare}")))
                    assertVerdictFill(device, By.desc("Evaluación de oferta ${s.fare}"), s.level)
                    if(index == 2) device.takeScreenshot(File(context.getExternalFilesDir(null), "uber-request-overlay.png"))
                    if(index == samples.lastIndex) {
                        // Returning to the actual idle map removes a held offer immediately, even via accessibility.
                        assertFalse(overlay.captureReady)
                        radar.process(Platform.UBER, listOf(ScreenText("Estás conectado"), ScreenText("$6.00"), ScreenText("1-5 min")))
                        assertTrue(radar.evaluations.value.isEmpty())
                        withContext(Dispatchers.Main) { overlay.show(radar.evaluations.value) }
                        assertTrue(device.wait(Until.gone(By.descStartsWith("Evaluación de oferta")), 3000))
                    }
                } finally {
                    withContext(Dispatchers.Main) { overlay.hide(); image.setImageDrawable(null) }
                    bitmap.recycle()
                }
            }
        } finally {
            withContext(Dispatchers.Main) { overlay.hide() }
            radar.stop(); prefs.setDevelopmentAccess(false); prefs.setScreenReadingConsent(previousConsent); db.close()
        }
    }
}
