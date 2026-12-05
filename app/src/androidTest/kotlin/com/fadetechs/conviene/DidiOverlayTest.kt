package com.fadetechs.conviene

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.fadetechs.conviene.core.*
import com.fadetechs.conviene.data.Preferences
import com.fadetechs.conviene.service.*
import com.fadetechs.conviene.ui.AppViewModel
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class DidiOverlayTest {
    @org.junit.Before fun bindFixtureAccount() {
        kotlinx.coroutines.runBlocking {
            com.fadetechs.conviene.data.Preferences(androidx.test.core.app.ApplicationProvider.getApplicationContext()).bindAccount("instrumentation-driver", false)
        }
    }
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    @Test fun rendersSeparateMarkersAtEachCardAndLeavesAcceptReachable() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.uiAutomation.executeShellCommand("appops set com.fadetechs.conviene SYSTEM_ALERT_WINDOW allow").use { descriptor ->
            android.os.ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { it.readBytes() }
        }
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val metrics = realScreenMetrics(context)
        val scale = metrics.widthPixels / 720f
        fun px(value: Int) = (value * scale).toInt()
        fun row(text: String, y: Int) = ScreenText(text, px(y), px(40), right = px(680), bottom = px(y + 35))
        val nodes = listOf(row("Centro de viajes", 100), row("Pon Tu Precio Nuevo", 310), row("$72.55", 385), row("(8 min 2.7 km)", 550), row("(16 min 10.7 km)", 645), row("Aceptar $72.55", 740), row("$78.55 $81.55 $84.55", 850),
            row("Pon Tu Precio Nuevo", 990), row("$76.90", 1080), row("(4 min 699 m)", 1290), row("(20 min 8.8 km)", 1420))
        val config = DriverConfig(energyPrice = decimal("20"), efficiency = 10.0, maintenancePerKm = decimal("1"), greenKm = decimal("6"), greenHour = decimal("180"), yellowKm = decimal("4"), yellowHour = decimal("100"), dailyGoal = decimal("1000"), overlaySeconds = 3, configured = true)
        val prefs = Preferences(context)
        runBlocking { prefs.saveConfig(config) }
        val values = OfferParser().parseOffers(Platform.DIDI, Country.MX, nodes).map { ScreenEvaluation(Profitability.evaluate(it.offer, config), it.cardBounds) }
        assertEquals(2, values.size)
        lateinit var vm: AppViewModel
        compose.runOnUiThread {
            vm = ViewModelProvider(compose.activity)[AppViewModel::class.java]
            vm.stopRadar()
            val fixture = android.widget.FrameLayout(compose.activity).apply { setBackgroundColor(0xff121212.toInt()) }
            for((index, item) in values.withIndex()) {
                val card = item.cardBounds!!
                val box = android.widget.LinearLayout(compose.activity).apply {
                    orientation = android.widget.LinearLayout.VERTICAL; setPadding(px(12), px(12), px(12), px(12)); setBackgroundColor(0xff282828.toInt())
                }
                fun label(text: String, size: Float) = android.widget.TextView(compose.activity).apply { this.text = text; textSize = size; setTextColor(android.graphics.Color.WHITE) }
                box.addView(label("Pon Tu Precio Nuevo", 16f)); box.addView(label("$${item.evaluation.offer.fare}", 28f))
                box.addView(android.view.View(compose.activity), android.widget.LinearLayout.LayoutParams(1, 0, 1f))
                box.addView(label("${item.evaluation.offer.pickupMinutes} min · ${item.evaluation.offer.pickupKm} km", 16f))
                box.addView(label("${item.evaluation.offer.tripMinutes} min · ${item.evaluation.offer.tripKm} km", 16f))
                if(index == 0) box.addView(android.widget.Button(compose.activity).apply {
                    text = "Aceptar $72.55"; isAllCaps = false; setBackgroundColor(0xffff650d.toInt())
                    setOnClickListener { text = "Aceptación probada" }
                })
                fixture.addView(box, android.widget.FrameLayout.LayoutParams(px(680), card.height).apply {
                    leftMargin = px(20); topMargin = card.top
                }
                )
            }
            compose.activity.setContentView(fixture)
        }
        val overlay = OverlayController(context, prefs, vm.radar, vm.repository)
        val device = UiDevice.getInstance(instrumentation)
        try {
            runBlocking { withContext(Dispatchers.Main) { overlay.show(values) } }
            var capturedEarly = false
            runBlocking { withContext(Dispatchers.Main) {
                assertFalse(overlay.captureReady)
                overlay.withoutOverlay { capturedEarly = true }
            } }
            assertFalse("Reading must not hide a newly shown panel", capturedEarly)
            val firstSelector = By.desc("Evaluación de oferta 72.55")
            val secondSelector = By.desc("Evaluación de oferta 76.90")
            assertTrue(device.wait(Until.hasObject(firstSelector), 10_000))
            assertTrue(device.wait(Until.hasObject(secondSelector), 10_000))
            assertTrue(device.hasObject(By.text("$5.41/km  |  $181.38/h")))
            assertTrue(device.hasObject(By.text("Total: 13.4 km · 24 min")))
            assertVerdictFill(device, firstSelector, Level.MEDIUM)
            assertVerdictFill(device, secondSelector, Level.HIGH)
            val originalMarker = device.findObject(firstSelector)
            val first = originalMarker.visibleBounds
            val second = device.findObject(secondSelector).visibleBounds
            assertTrue(first.centerY() in values[0].cardBounds!!.top until values[0].cardBounds!!.bottom)
            assertTrue(second.centerY() in values[1].cardBounds!!.top until values[1].cardBounds!!.bottom)
            assertTrue(first.bottom < second.top)
            assertTrue(first.width() >= (metrics.widthPixels * 0.65).toInt())
            runBlocking { withContext(Dispatchers.Main) {
                overlay.show(values)
                overlay.show(values.map { it.copy(cardBounds = it.cardBounds!!.let { b -> b.copy(top = b.top + 2, bottom = b.bottom + 2) }) })
            } }
            // A detached/recreated window makes this original UiObject stale.
            assertEquals(first, originalMarker.visibleBounds)
            // Captures must see the underlying card instead of our own metrics.
            runBlocking { delay(3100) }
            runBlocking { withContext(Dispatchers.Main) {
                assertTrue(overlay.captureReady)
                overlay.withoutOverlay { withContext(Dispatchers.IO) { assertFalse(device.hasObject(firstSelector)) } }
                assertFalse(overlay.captureReady)
            } }
            assertTrue(device.wait(Until.hasObject(firstSelector), 5000))
            // Visual evidence uses this anonymous fixture, never the user's live driver account.
            device.takeScreenshot(File(context.getExternalFilesDir(null), "didi-multiple-markers.png"))
            device.findObject(By.text("Aceptar $72.55")).click()
            assertTrue(device.wait(Until.hasObject(By.text("Aceptación probada")), 3000))
            val moved = values.map { it.copy(cardBounds = it.cardBounds!!.let { b -> b.copy(top = b.top - px(120), bottom = b.bottom - px(120)) }) }
            runBlocking { withContext(Dispatchers.Main) { overlay.show(moved) } }
            assertTrue(device.wait(Until.hasObject(firstSelector), 5000))
            compose.waitUntil(5000) { device.findObject(firstSelector)?.visibleBounds?.top?.let { it < first.top } == true }
            assertTrue(device.findObject(firstSelector).visibleBounds.top < first.top)
            val beforeDrag = device.findObject(firstSelector).visibleBounds
            device.swipe(beforeDrag.centerX(), beforeDrag.centerY(), beforeDrag.centerX() - px(30), beforeDrag.centerY() + px(75), 30)
            compose.waitUntil(5000) { device.findObject(firstSelector)?.visibleBounds?.top?.let { it > beforeDrag.top + px(30) } == true }
            val afterDrag = device.findObject(firstSelector).visibleBounds
            assertTrue(afterDrag.top > beforeDrag.top + px(30))
            assertTrue(afterDrag.left < beforeDrag.left)
            runBlocking { withContext(Dispatchers.Main) { overlay.show(moved) } }
            assertEquals("Reader updates must preserve the user's position", afterDrag, device.findObject(firstSelector).visibleBounds)
            val refreshed = moved.mapIndexed { index, item ->
                if(index == 0) item.copy(evaluation = Profitability.evaluate(item.evaluation.offer.copy(fare = decimal("73.55")), config)) else item
            }
            runBlocking { withContext(Dispatchers.Main) { overlay.show(refreshed) } }
            val refreshedSelector = By.desc("Evaluación de oferta 73.55")
            assertTrue(device.wait(Until.hasObject(refreshedSelector), 5000))
            assertEquals(afterDrag, device.findObject(refreshedSelector).visibleBounds)
            assertTrue(device.hasObject(By.text("$5.49/km  |  $183.88/h")))
            // Tapping still opens detail; dragging must not trigger the click action.
            device.findObject(refreshedSelector).click()
            val detailSelector = By.desc("Arrastra para mover la tarjeta")
            assertTrue(device.wait(Until.hasObject(detailSelector), 5000))
            val detailBefore = device.findObject(detailSelector).visibleBounds
            device.swipe(detailBefore.centerX(), detailBefore.centerY(), detailBefore.centerX(), detailBefore.centerY() + px(80), 30)
            compose.waitUntil(5000) { device.findObject(detailSelector)?.visibleBounds?.top?.let { it > detailBefore.top + px(30) } == true }
            val detailAfter = device.findObject(detailSelector).visibleBounds
            assertTrue(detailAfter.top > detailBefore.top + px(30))
            runBlocking { withContext(Dispatchers.Main) { overlay.show(refreshed) } }
            assertEquals(detailAfter, device.findObject(detailSelector).visibleBounds)
            fun doubleTap(bounds: android.graphics.Rect) {
                val x = bounds.centerX().toFloat()
                val y = bounds.centerY().toFloat()
                repeat(2) {
                    val down = android.os.SystemClock.uptimeMillis()
                    for(action in listOf(android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP)) {
                        val event = android.view.MotionEvent.obtain(down, android.os.SystemClock.uptimeMillis(), action, x, y, 0).apply {
                            source = android.view.InputDevice.SOURCE_TOUCHSCREEN
                        }
                        instrumentation.uiAutomation.injectInputEvent(event, true)
                        event.recycle()
                        android.os.SystemClock.sleep(30)
                    }
                }
            }
            // A double tap closes detail without invoking any of its financial actions.
            doubleTap(detailAfter)
            assertTrue(device.wait(Until.gone(detailSelector), 5000))
            assertTrue(vm.radar.overlayBounds.value.isEmpty())
            runBlocking { withContext(Dispatchers.Main) {
                vm.radar.evaluations.value = values
                overlay.show(values)
            } }
            assertTrue(device.wait(Until.hasObject(firstSelector), 5000))
            doubleTap(device.findObject(firstSelector).visibleBounds)
            assertTrue(device.wait(Until.gone(firstSelector), 5000))
            assertTrue("Double tap must leave other offers visible", device.hasObject(secondSelector))
            assertFalse("Double tap must not open detail", device.hasObject(detailSelector))
            assertEquals(listOf(values[1]), vm.radar.evaluations.value)
            assertEquals(1, vm.radar.overlayBounds.value.size)
            runBlocking { withContext(Dispatchers.Main) { overlay.hide() } }
            runBlocking { withContext(Dispatchers.Main) { overlay.show(moved.take(1)) } }
            assertTrue(device.wait(Until.gone(secondSelector), 5000))
        } finally { runBlocking { withContext(Dispatchers.Main) { overlay.hide() } } }
    }
}
