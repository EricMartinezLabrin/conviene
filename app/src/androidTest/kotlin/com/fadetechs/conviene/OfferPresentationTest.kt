package com.fadetechs.conviene

import android.app.NotificationManager
import android.content.Context
import android.os.SystemClock
import android.view.WindowManager
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.app.NotificationCompat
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

@RunWith(AndroidJUnit4::class)
class OfferPresentationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private fun shell(command: String) = instrumentation.uiAutomation.executeShellCommand(command).use {
        android.os.ParcelFileDescriptor.AutoCloseInputStream(it).use { stream -> stream.readBytes() }
    }
    private fun evaluation() = Evaluation(Offer(id = "presentation", platform = Platform.DIDI, country = Country.MX,
        fare = decimal("100"), pickupKm = 1.0, tripKm = 9.0, pickupMinutes = 2.0, tripMinutes = 18.0),
        DriverConfig(overlaySeconds = 3), Level.LOW)

    @Test fun largeCardKeepsFinancialDetailsCollapsedAndMainMetricsVisible() {
        shell("appops set ${context.packageName} SYSTEM_ALERT_WINDOW allow")
        lateinit var vm: AppViewModel
        compose.runOnUiThread { vm = ViewModelProvider(compose.activity)[AppViewModel::class.java] }
        val prefs = Preferences(context)
        runBlocking { prefs.bindAccount("presentation-fixture", false) }
        val overlay = OverlayController(context, prefs, vm.radar, vm.repository)
        val device = UiDevice.getInstance(instrumentation)
        val value = evaluation().let { it.copy(offer = it.offer.copy(simulated = true), level = Level.HIGH) }
        try {
            runBlocking { withContext(Dispatchers.Main) { overlay.show(listOf(ScreenEvaluation(value))) } }
            assertTrue(device.wait(Until.hasObject(By.text("$100.00  |  10.0 km")), 5_000))
            assertTrue(device.hasObject(By.text("$10.00/km  |  $300.00/h")))
            assertFalse(device.hasObject(By.textStartsWith("Neta estimada:")))
            device.takeScreenshot(java.io.File(context.getExternalFilesDir(null), "compact-offer.png"))
            device.findObject(By.text("Detalle")).click()
            assertTrue(device.wait(Until.hasObject(By.textStartsWith("Neta estimada:")), 5_000))
        } finally { compose.runOnUiThread { overlay.hide() } }
    }

    @Test fun realOfferIsQuietAndLocalWithoutMessagingOrCarIntegration() {
        checkQuietPhoneNotification(simulated = false)
    }

    @Test fun simulatedOfferIsQuietAndLocalWithoutMessagingOrCarIntegration() {
        checkQuietPhoneNotification(simulated = true)
    }

    private fun checkQuietPhoneNotification(simulated: Boolean) {
        shell("pm grant ${context.packageName} android.permission.POST_NOTIFICATIONS")
        lateinit var vm: AppViewModel
        compose.runOnUiThread { vm = ViewModelProvider(compose.activity)[AppViewModel::class.java] }
        val notifications = OfferNotifications(context, vm.radar)
        val manager = context.getSystemService(NotificationManager::class.java)
        val value = evaluation().let { it.copy(offer = it.offer.copy(simulated = simulated)) }
        fun awaitNotification(importance: Int): android.service.notification.StatusBarNotification {
            compose.waitUntil(5_000) {
                manager.activeNotifications.any { it.tag == "conviene-offer:presentation" &&
                    manager.getNotificationChannel(it.notification.channelId).importance == importance }
            }
            return manager.activeNotifications.single { it.tag == "conviene-offer:presentation" }
        }
        try {
            compose.runOnUiThread { notifications.update(listOf(value), "fixture", true) }
            val active = awaitNotification(NotificationManager.IMPORTANCE_LOW)
            val notification = active.notification
            assertEquals(NotificationManager.IMPORTANCE_LOW, manager.getNotificationChannel(notification.channelId).importance)
            assertEquals(NotificationCompat.PRIORITY_LOW, notification.priority)
            assertNull(manager.getNotificationChannel(notification.channelId).sound)
            assertEquals(if (simulated) "PRUEBA · No conviene" else "No conviene", notification.extras.getCharSequence(android.app.Notification.EXTRA_TITLE).toString())
            val text = notification.extras.getCharSequence(android.app.Notification.EXTRA_BIG_TEXT).toString()
            assertTrue(text.contains("100.00 MXN") && text.contains("10.00/km") && text.contains("300.00/h") && text.contains("10.0 km"))
            assertTrue(text.contains("Tiempo total: 20 min"))
            assertFalse(text.contains("responde", ignoreCase = true))
            assertNull(NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification))
            assertEquals(NotificationCompat.CATEGORY_STATUS, notification.category)
            assertTrue(notification.flags and android.app.Notification.FLAG_LOCAL_ONLY != 0)
            assertFalse(notification.extras.containsKey("android.car.EXTENSIONS"))
            assertFalse(notification.actions.any { !it.remoteInputs.isNullOrEmpty() })
            assertTrue(notification.actions.any { it.title.toString() == "Descartar" })
            val appInfo = context.packageManager.getApplicationInfo(context.packageName, android.content.pm.PackageManager.GET_META_DATA)
            assertFalse(appInfo.metaData?.containsKey("com.google.android.gms.car.application") == true)
            // A repeated update neither promotes the phone channel nor duplicates the alert.
            compose.runOnUiThread { notifications.update(listOf(value), "fixture", true) }
            awaitNotification(NotificationManager.IMPORTANCE_LOW)
            assertEquals(1, manager.activeNotifications.count { it.tag == active.tag })
            compose.runOnUiThread { notifications.update(emptyList(), "fixture", true) }
            compose.waitUntil(5_000) { manager.activeNotifications.none { it.tag == active.tag } }
        } finally { compose.runOnUiThread { notifications.clear() } }
    }

    @Test fun uncertainGeometryKeepsEveryColorVisibleAndLetsTouchesReachTheUnderlyingApp() {
        shell("appops set ${context.packageName} SYSTEM_ALERT_WINDOW allow")
        lateinit var vm: AppViewModel
        compose.runOnUiThread { vm = ViewModelProvider(compose.activity)[AppViewModel::class.java] }
        val prefs = Preferences(context)
        runBlocking { prefs.bindAccount("presentation-fixture", false) }
        val overlay = OverlayController(context, prefs, vm.radar, vm.repository)
        val device = UiDevice.getInstance(instrumentation)
        val metrics = realScreenMetrics(context)
        val card = ScreenBounds(0, 0, metrics.widthPixels, metrics.heightPixels)
        val rejected = java.util.concurrent.atomic.AtomicBoolean(false)
        compose.runOnUiThread {
            compose.activity.setContentView(android.widget.Button(compose.activity).apply {
                text = "Rechazar debajo de la tarjeta"
                setOnClickListener { rejected.set(true) }
            })
        }
        try {
            for (level in Level.entries) {
                runBlocking { withContext(Dispatchers.Main) {
                    vm.radar.overlaySafety.value = null
                    overlay.show(listOf(ScreenEvaluation(evaluation().copy(level = level), card)))
                } }
                // Non-touchable windows are omitted from UI Automator's accessibility tree.
                compose.waitUntil(5_000) { vm.radar.overlayBounds.value.isNotEmpty() }
                val bounds = vm.radar.overlayBounds.value.single()
                device.takeScreenshot(java.io.File(context.getExternalFilesDir(null), "touch-through-$level.png"))
                rejected.set(false)
                device.click(bounds.left + bounds.width / 2, bounds.centerY)
                device.waitForIdle()
                assertTrue("$level must not consume a tap intended for the underlying reject button", rejected.get())
            }
        } finally { compose.runOnUiThread { overlay.hide(); vm.radar.overlaySafety.value = null } }
    }

    @Test fun everyVerdictCanCoverOfferButProtectsRejectAndStaysVisibleWithoutFreshGeometry() {
        shell("appops set ${context.packageName} SYSTEM_ALERT_WINDOW allow")
        lateinit var vm: AppViewModel
        compose.runOnUiThread { vm = ViewModelProvider(compose.activity)[AppViewModel::class.java] }
        val prefs = Preferences(context)
        runBlocking { prefs.bindAccount("presentation-fixture", false) }
        val overlay = OverlayController(context, prefs, vm.radar, vm.repository)
        val device = UiDevice.getInstance(instrumentation)
        val metrics = realScreenMetrics(context)
        fun dp(value: Int) = (value * metrics.density).toInt()
        val window = context.getSystemService(WindowManager::class.java).currentWindowMetrics
        val inset = window.windowInsets.getInsetsIgnoringVisibility(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout())
        val top = window.bounds.top + inset.top
        val card = ScreenBounds(0, top + dp(100), metrics.widthPixels, metrics.heightPixels)
        val close = ScreenBounds(metrics.widthPixels - dp(48), top, metrics.widthPixels, top + dp(48))
        val rejected = java.util.concurrent.atomic.AtomicBoolean(false)
        compose.runOnUiThread {
            val fixture = android.widget.FrameLayout(compose.activity)
            fixture.setBackgroundColor(0xff191919.toInt())
            fixture.addView(android.widget.Button(compose.activity).apply {
                text = "Rechazar prueba"; isAllCaps = false; setOnClickListener { rejected.set(true) }
            }, android.widget.FrameLayout.LayoutParams(metrics.widthPixels, dp(48)).apply { topMargin = metrics.heightPixels - dp(180) })
            compose.activity.setContentView(fixture)
        }
        val rejectSelector = By.text("Rechazar prueba")
        assertTrue(device.wait(Until.hasObject(rejectSelector), 5_000))
        val target = device.findObject(rejectSelector).visibleBounds
        val reject = ScreenBounds(target.left, target.top, target.right, target.bottom)
        val value = evaluation()
        val selector = By.desc("Evaluación de oferta 100.00")
        fun show(safety: OverlaySafety?) = runBlocking { withContext(Dispatchers.Main) {
            vm.radar.overlaySafety.value = safety
            overlay.show(listOf(ScreenEvaluation(value, card)))
        } }
        try {
            show(OverlaySafety(listOf(close, reject), listOf(card), SystemClock.elapsedRealtime(), vm.radar.screenRevision))
            assertTrue(device.wait(Until.hasObject(selector), 5_000))
            val bounds = device.findObject(selector).visibleBounds
            assertTrue("Full colored card may cover the offer", bounds.bottom > card.top)
            assertFalse(bounds.intersect(android.graphics.Rect(close.left, close.top, close.right, close.bottom)))
            assertFalse(bounds.intersect(android.graphics.Rect(reject.left, reject.top, reject.right, reject.bottom)))
            assertTrue(device.hasObject(By.text("No conviene · $100.00")))
            assertTrue(device.hasObject(By.text("$10.00/km  |  $300.00/h")))
            device.takeScreenshot(java.io.File(context.getExternalFilesDir(null), "safe-low-offer.png"))
            show(OverlaySafety(listOf(close, reject), listOf(card), SystemClock.elapsedRealtime(), vm.radar.screenRevision))
            device.swipe(bounds.centerX(), bounds.centerY(), reject.left + reject.width / 2, reject.centerY, 12)
            val afterDrag = device.findObject(selector).visibleBounds
            assertFalse("Dragging cannot cover reject", afterDrag.intersect(android.graphics.Rect(reject.left, reject.top, reject.right, reject.bottom)))
            device.findObject(rejectSelector).click()
            device.waitForIdle()
            assertTrue("Reject remains clickable", rejected.get())
            show(null)
            compose.waitUntil(5_000) { vm.radar.overlayBounds.value.isNotEmpty() }
            show(OverlaySafety(listOf(close, reject), listOf(card), SystemClock.elapsedRealtime() - 3_000, vm.radar.screenRevision))
            assertTrue(vm.radar.overlayBounds.value.isNotEmpty())
            show(OverlaySafety(listOf(close, reject), listOf(card), SystemClock.elapsedRealtime(), vm.radar.screenRevision))
            assertTrue(device.wait(Until.hasObject(selector), 5_000))
            compose.runOnUiThread {
                vm.radar.overlaySafety.value = vm.radar.overlaySafety.value!!.copy(observedAt = SystemClock.elapsedRealtime() - 3_000)
                overlay.expireSafety()
            }
            assertTrue(vm.radar.overlayBounds.value.isNotEmpty())
            for (level in Level.entries) {
                runBlocking { withContext(Dispatchers.Main) {
                    vm.radar.overlaySafety.value = OverlaySafety(listOf(close, reject), listOf(card), SystemClock.elapsedRealtime(), vm.radar.screenRevision)
                    overlay.show(listOf(ScreenEvaluation(value.copy(level = level), card)))
                } }
                assertTrue(device.wait(Until.hasObject(selector), 5_000))
                assertTrue(device.hasObject(By.text("${level.label()} · $100.00")))
            }
            show(null)
            assertTrue(vm.radar.overlayBounds.value.isNotEmpty())
        } finally { compose.runOnUiThread { overlay.hide(); vm.radar.overlaySafety.value = null } }
    }
}
