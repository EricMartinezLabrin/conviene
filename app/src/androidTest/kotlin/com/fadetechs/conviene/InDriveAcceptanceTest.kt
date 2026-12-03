package com.fadetechs.conviene

import android.content.Context
import android.graphics.*
import android.widget.ImageView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.fadetechs.conviene.core.*
import com.fadetechs.conviene.data.*
import com.fadetechs.conviene.service.*
import com.fadetechs.conviene.ui.AppViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class InDriveAcceptanceTest {
    @org.junit.Before fun bindFixtureAccount() {
        kotlinx.coroutines.runBlocking {
            com.fadetechs.conviene.data.Preferences(androidx.test.core.app.ApplicationProvider.getApplicationContext()).bindAccount("instrumentation-driver", false)
        }
    }
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private fun config() = DriverConfig(energyPrice = decimal("20"), efficiency = 10.0,
        maintenancePerKm = decimal("1"), greenKm = decimal("6"), yellowKm = decimal("4"),
        greenHour = decimal("0"), yellowHour = decimal("0"), dailyGoal = decimal("1000"),
        enabled = setOf(Platform.INDRIVE), configured = true)

    /** Anonymous dark cards with the observed colored pills and banknote/SPEI icons. */
    private fun fixture(banknotes: Boolean): Bitmap {
        val bitmap = Bitmap.createBitmap(1080, 2400, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap).apply { drawColor(0xff151515.toInt()) }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        fun text(value: String, x: Float, y: Float, size: Float, color: Int = Color.WHITE) {
            paint.color = color; paint.textSize = size; paint.typeface = Typeface.DEFAULT_BOLD
            canvas.drawText(value, x, y, paint)
        }
        text("Ocupado", 80f, 140f, 52f)
        for(index in 0..2) {
            val top = 250f + index * 650
            paint.color = 0xff202020.toInt(); canvas.drawRoundRect(20f, top - 20, 1060f, top + 500, 35f, 35f, paint)
            if(index == 2) {
                paint.color = 0xffc2f52b.toInt(); canvas.drawRoundRect(40f, top, 180f, top + 60, 20f, 20f, paint)
                text("SPEI", 55f, top + 44, 40f, Color.BLACK)
                paint.color = 0xff85cef5.toInt(); canvas.drawRoundRect(195f, top, 370f, top + 60, 20f, 20f, paint)
                text("Viaje", 210f, top + 44, 40f, Color.BLACK)
            } else {
                paint.color = 0xff85cef5.toInt(); canvas.drawRoundRect(40f, top, if(index == 0) 330f else 220f, top + 60, 20f, 20f, paint)
                text(if(index == 0) "Repartidor" else "Viaje", 55f, top + 44, 40f, Color.BLACK)
            }
            text("MXN${if(index == 1) "90" else "50"}", 55f, top + 140, 70f)
            val cx = 965f; val cy = top + 115
            paint.color = if(index == 2) 0xff16378c.toInt() else 0xff145e36.toInt()
            canvas.drawCircle(cx, cy, 43f, paint)
            if(index == 2) text("SPEI", 926f, cy + 12, 28f)
            else if(banknotes) {
                paint.color = 0xffbedf16.toInt(); canvas.drawRoundRect(cx - 27, cy - 14, cx + 27, cy + 14, 2f, 2f, paint)
                paint.color = 0xff145e36.toInt(); canvas.drawCircle(cx, cy, 9f, paint)
            }
            text("Origen de prueba", 55f, top + 270, 42f)
            text(listOf("0.7 km", "1.9 km", "4.4 km")[index], 825f, top + 270, 48f)
            text("Destino de prueba", 55f, top + 350, 42f)
            text(listOf("6.0 km", "12.3 km", "4.3 km")[index], 825f, top + 350, 48f)
            text("5.0 (10)", 55f, top + 420, 38f)
        }
        text("Solicitudes de viaje", 40f, 2300f, 42f)
        return bitmap
    }

    @Test fun realOcrReadsCashAndSpeiAndShowsSeparateDistanceOnlyPreferenceVerdicts() = runBlocking {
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
        val visible = fixture(true); val obscured = fixture(false)
        val image = ImageView(compose.activity)
        val filtered = config().copy(inDrivePayments = setOf(PaymentMethod.CASH), inDriveServices = setOf(ServiceType.RIDE))
        try {
            prefs.saveConfig(filtered); prefs.setDevelopmentAccess(true); prefs.setScreenReadingConsent(true)
            radar.active.value = true; radar.foregroundPackage.value = Platform.INDRIVE.packageName
            withContext(Dispatchers.Main) { image.setImageBitmap(visible); compose.activity.setContentView(image) }
            withTimeout(60_000) { reader.read(visible, Platform.INDRIVE, radar.screenRevision, emptyList(), "Prueba inDrive") }
            val values = radar.evaluations.value
            assertEquals(3, values.size)
            assertEquals(listOf(PaymentMethod.CASH, PaymentMethod.CASH, PaymentMethod.SPEI), values.map { it.evaluation.offer.paymentMethod })
            assertEquals(listOf(ServiceType.DELIVERY, ServiceType.RIDE, ServiceType.RIDE), values.map { it.evaluation.offer.serviceType })
            assertEquals(listOf(Level.LOW, Level.HIGH, Level.LOW), values.map { it.evaluation.level })
            assertEquals(listOf("7.46", "6.34", "5.75"), values.map { it.evaluation.offeredPerKm!!.money(Country.MX).toPlainString() })
            assertTrue(values.all { it.evaluation.offer.totalMinutes == null && it.evaluation.offeredPerHour == null && it.evaluation.net != null })
            withContext(Dispatchers.Main) { overlay.show(values) }
            device.takeScreenshot(File(context.getExternalFilesDir(null), "indrive-render-check.png"))
            assertTrue("Cards=${values.map { it.cardBounds }} overlays=${radar.overlayBounds.value}", device.wait(Until.hasObject(By.text("Efectivo · Repartidor")), 5000))
            assertTrue(device.hasObject(By.text("Efectivo · Viaje")))
            assertTrue(device.hasObject(By.text("SPEI · Viaje")))
            assertTrue(device.hasObject(By.text("Tipo de servicio no aceptado")))
            assertTrue(device.hasObject(By.text("Forma de pago no aceptada")))
            assertFalse(device.hasObject(By.textContains("/h")))
            assertTrue(device.hasObject(By.text("$7.46/km  |  6.7 km")))
            assertTrue(device.hasObject(By.text("$6.34/km  |  14.2 km")))
            val markerBounds = device.findObjects(By.descStartsWith("Evaluación de oferta")).map { it.visibleBounds }.sortedBy { it.top }
            assertEquals(3, markerBounds.size)
            assertTrue(markerBounds.zipWithNext().all { (a, b) -> a.bottom < b.top })
            device.takeScreenshot(File(context.getExternalFilesDir(null), "indrive-preferences.png"))

            // A green circle without a recognizable banknote must not be guessed as cash.
            withContext(Dispatchers.Main) { image.setImageBitmap(obscured) }
            withTimeout(60_000) { reader.read(obscured, Platform.INDRIVE, radar.screenRevision, emptyList(), "Prueba icono no identificado") }
            val unreadable = radar.evaluations.value
            assertEquals(PaymentMethod.UNKNOWN, unreadable[1].evaluation.offer.paymentMethod)
            assertEquals(Level.UNKNOWN, unreadable[1].evaluation.level)
            assertTrue(EvaluationReason.PAYMENT_UNKNOWN in unreadable[1].evaluation.reasons)
            withContext(Dispatchers.Main) { overlay.show(unreadable) }
            assertTrue(device.wait(Until.hasObject(By.text("Forma de pago no identificada")), 5000))
        } finally {
            withContext(Dispatchers.Main) { overlay.hide(); image.setImageDrawable(null) }
            visible.recycle(); obscured.recycle(); radar.stop(); prefs.setDevelopmentAccess(false); prefs.setScreenReadingConsent(previousConsent); db.close()
        }
    }

    @Test fun paymentAndServiceSelectionsPersistFromSettings() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = Preferences(context)
        runBlocking { prefs.saveConfig(config()) }
        lateinit var vm: AppViewModel
        compose.runOnIdle { vm = ViewModelProvider(compose.activity)[AppViewModel::class.java] }
        compose.waitUntil(5000) { vm.config.value.enabled == setOf(Platform.INDRIVE) }
        compose.onNodeWithTag("nav_settings").performClick()
        compose.onNodeWithContentDescription("Opciones de reglas").performScrollTo().performClick()
        compose.onNodeWithText("Ajustes avanzados").performClick()
        for(tag in listOf("indrive_payment_CARD", "indrive_payment_SPEI", "indrive_service_DELIVERY", "indrive_service_RIDE_PLUS")) {
            compose.onNodeWithTag(tag).performScrollTo().assertIsOn().performClick()
        }
        compose.onNodeWithText("Guardar configuración").performScrollTo().performClick()
        compose.waitUntil(5000) { vm.config.value.inDrivePayments == setOf(PaymentMethod.CASH) && vm.config.value.inDriveServices == setOf(ServiceType.RIDE) }
        compose.onNodeWithTag("nav_home").performClick()
        compose.onNodeWithTag("nav_settings").performClick()
        compose.onNodeWithContentDescription("Opciones de reglas").performScrollTo().performClick()
        compose.onNodeWithText("Ajustes avanzados").performClick()
        compose.onNodeWithTag("indrive_payment_CASH").performScrollTo().assertIsOn()
        compose.onNodeWithTag("indrive_payment_SPEI").performScrollTo().assertIsOff()
        compose.onNodeWithTag("indrive_service_RIDE").performScrollTo().assertIsOn()
        compose.onNodeWithTag("indrive_service_DELIVERY").performScrollTo().assertIsOff()
    }
}
