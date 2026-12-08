package com.fadetechs.conviene

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.room.Room
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.fadetechs.conviene.core.*
import com.fadetechs.conviene.data.*
import com.fadetechs.conviene.ui.AppViewModel
import com.fadetechs.conviene.service.RadarService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class AndroidAcceptanceTest {
    @org.junit.Before fun bindFixtureAccount() {
        kotlinx.coroutines.runBlocking {
            com.fadetechs.conviene.data.Preferences(androidx.test.core.app.ApplicationProvider.getApplicationContext()).bindAccount("instrumentation-driver", false)
        }
    }
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private fun shell(command: String) = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command).use { descriptor ->
        android.os.ParcelFileDescriptor.AutoCloseInputStream(descriptor).bufferedReader().use { it.readText() }.trim()
    }
    @Test fun opensConfigurationAndPremiumWithoutSubscription() {
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        fun screenshot(name: String) {
            compose.waitForIdle()
            device.takeScreenshot(File(context.getExternalFilesDir(null), "design-$name.png"))
        }
        compose.onNodeWithTag("nav_home").performClick()
        screenshot("home")
        compose.onNodeWithText("Permisos").performScrollTo().performClick()
        compose.onNode(hasText("Overlay:", substring = true)).performScrollTo().assertIsDisplayed()
        device.pressBack()
        compose.waitForIdle()
        compose.onNodeWithTag("nav_history").performClick()
        compose.onNodeWithTag("finance_heading").assertIsDisplayed()
        screenshot("finances")
        compose.onNodeWithTag("nav_market").performClick()
        compose.onNodeWithText("¿Dónde estacioné?").performScrollTo().assertIsDisplayed()
        screenshot("parking")
        compose.onNodeWithTag("nav_settings").performClick()
        compose.onNodeWithText("Vehículo y reglas").assertIsDisplayed()
        screenshot("settings")
        compose.onNodeWithContentDescription("Opciones de reglas").performScrollTo().performClick()
        compose.onNodeWithText("Ajustes avanzados").performClick()
        compose.onNodeWithText("Guardar configuración").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("nav_premium").performClick()
        compose.onNodeWithText("Conviene Premium").assertIsDisplayed()
        screenshot("premium")
    }
    @Test fun roomKeepsOfferAndTripAndDoesNotDoubleDeduct() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, ConvieneDatabase::class.java).build()
        try {
            val repository = LedgerRepository(db, db.records())
            val config = DriverConfig(energyPrice = decimal("20"), efficiency = 10.0, maintenancePerKm = decimal("1"), greenKm = decimal("6"), greenHour = decimal("180"), yellowKm = decimal("4"), yellowHour = decimal("100"), dailyGoal = decimal("1000"), configured = true)
            val evaluation = Profitability.evaluate(Offer(platform = Platform.UBER, country = Country.MX, fare = decimal("100"), pickupKm = 1.0, tripKm = 9.0, pickupMinutes = 2.0, tripMinutes = 18.0), config)
            repository.offer(evaluation)
            repository.pending(evaluation)
            repository.pending(evaluation)
            val initial = repository.ledger.first()
            assertEquals(1, initial.offers.size); assertEquals(1, initial.trips.size)
            repository.trip(initial.trips.single().copy(status = TripStatus.COMPLETED, finalIncome = decimal("100")))
            repository.expense(Expense(country = Country.MX, category = ExpenseCategory.FUEL, amount = decimal("20")))
            val ledger = repository.ledger.first()
            val summary = Finance.summarize(ledger.trips, ledger.expenses, ledger.extras)
            assertEquals(0, decimal("70").compareTo(summary.estimatedNet))
            assertEquals(0, decimal("80").compareTo(summary.cashNet))
            assertEquals(decimal("20"), ledger.trips.single().evaluation.config.energyPrice)
            repository.delete(ledger.trips.single().id, "trip")
            assertEquals(1, repository.ledger.first().offers.size)
        } finally { db.close() }
    }
    @Test fun simulationShowsNativeOverlayWithoutPurchase() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.uiAutomation.executeShellCommand("appops set com.fadetechs.conviene SYSTEM_ALERT_WINDOW allow").use { descriptor ->
            android.os.ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { it.readBytes() }
        }
        val config = DriverConfig(energyPrice = decimal("20"), efficiency = 10.0, maintenancePerKm = decimal("1"), greenKm = decimal("6"), greenHour = decimal("180"), yellowKm = decimal("4"), yellowHour = decimal("100"), dailyGoal = decimal("1000"), configured = true, overlaySeconds = 30)
        val prefs = Preferences(ApplicationProvider.getApplicationContext())
        val previousConsent = runBlocking { prefs.screenReadingConsent.first() }
        // Simulation must keep working when screen-reading consent was declined or withdrawn.
        runBlocking { prefs.saveConfig(config); prefs.setScreenReadingConsent(false) }
        try {
            compose.onNodeWithTag("nav_home").performClick()
            compose.waitUntil(5000) { compose.onAllNodesWithText("Probar tarjeta flotante (Simular oferta)").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Probar tarjeta flotante (Simular oferta)").performScrollTo().performClick()
            val device = UiDevice.getInstance(instrumentation)
            assertTrue("Native overlay did not appear", device.wait(Until.hasObject(By.textContains("PRUEBA ·")), 10_000))
            device.findObject(By.text("Detalle")).click()
            assertTrue(device.wait(Until.hasObject(By.textContains("Mantenimiento:")), 5000))
            device.findObject(By.text("Cerrar")).click()
            assertTrue(device.wait(Until.gone(By.textContains("PRUEBA ·")), 5000))
        } finally {
            runBlocking { prefs.setScreenReadingConsent(previousConsent) }
        }
    }
    @Test fun detectorNotificationFollowsStopAndPreservesCause() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefs = Preferences(context)
        val previousConsent = runBlocking { prefs.screenReadingConsent.first() }
        val previousServices = shell("settings get secure enabled_accessibility_services")
        val previousEnabled = shell("settings get secure accessibility_enabled")
        val component = "com.fadetechs.conviene/com.fadetechs.conviene.service.OfferAccessibilityService"
        lateinit var vm: AppViewModel
        compose.runOnIdle { vm = ViewModelProvider(compose.activity)[AppViewModel::class.java] }
        try {
            shell("appops set com.fadetechs.conviene SYSTEM_ALERT_WINDOW allow")
            if(android.os.Build.VERSION.SDK_INT >= 33) shell("pm grant com.fadetechs.conviene android.permission.POST_NOTIFICATIONS")
            shell("settings put secure enabled_accessibility_services $component")
            shell("settings put secure accessibility_enabled 1")
            val config = DriverConfig(energyPrice = decimal("20"), efficiency = 10.0, maintenancePerKm = decimal("1"), greenKm = decimal("6"), greenHour = decimal("180"), yellowKm = decimal("4"), yellowHour = decimal("100"), dailyGoal = decimal("1000"), configured = true)
            runBlocking { prefs.saveConfig(config); prefs.setDevelopmentAccess(true); prefs.setScreenReadingConsent(false) }
            compose.waitUntil(5000) { vm.config.value.configured }
            compose.waitUntil(5000) {
                compose.onAllNodes(hasTestTag("radar_control") and isEnabled()).fetchSemanticsNodes().size == 1
            }
            val manager = context.getSystemService(android.app.NotificationManager::class.java)
            fun radarTitle() = manager.activeNotifications.firstOrNull { it.id == RadarService.NOTIFICATION_ID }?.notification?.extras?.getString(android.app.Notification.EXTRA_TITLE)
            // A permission enabled directly in Android settings does not replace in-app consent.
            compose.onNodeWithTag("radar_control").performScrollTo().performClick()
            compose.waitUntil(5_000) { vm.error.value?.contains("acepta el aviso") == true }
            assertFalse(vm.radar.active.value)
            assertNull(radarTitle())
            compose.onNodeWithText("Entendido").performClick()
            runBlocking { prefs.setScreenReadingConsent(true) }
            compose.onNodeWithTag("radar_control").performScrollTo().performClick()
            try {
                compose.waitUntil(10_000) { vm.radar.active.value && radarTitle() == "Conviene: detector activo" }
            } catch(e: Throwable) {
                throw AssertionError("Radar=${vm.radar.active.value}; aviso=${radarTitle()}; motivo=${vm.radar.message.value}; error=${vm.error.value}; lectura=${vm.radar.ocrStatus.value}", e)
            }
            // Previewing an offer must not disable an already running detector.
            compose.runOnUiThread { vm.startRadar(simulation = true) }
            compose.waitUntil(5000) {
                vm.radar.evaluations.value.singleOrNull()?.evaluation?.offer?.simulated == true &&
                    !vm.radar.starting.value && radarTitle() == "Conviene: detector activo"
            }
            assertTrue(vm.radar.active.value)
            assertEquals("Conviene: detector activo", radarTitle())
            val cause = "Accesibilidad interrumpida; vuelve a iniciar el detector"
            compose.runOnUiThread { vm.radar.stop(cause) }
            compose.waitUntil(5000) {
                !vm.radar.active.value && radarTitle() == null &&
                    context.getSystemService(android.app.ActivityManager::class.java).getRunningServices(100).none { it.service.className == RadarService::class.java.name }
            }
            assertEquals(cause, vm.radar.message.value)
            // A subsequent start must not be reset by teardown of the old service.
            compose.runOnUiThread { vm.startRadar() }
            compose.waitUntil(10_000) { vm.radar.active.value && radarTitle() == "Conviene: detector activo" }
            compose.runOnUiThread { vm.stopRadar() }
            compose.waitUntil(5000) { !vm.radar.active.value && radarTitle() == null }
        } finally {
            compose.runOnUiThread { vm.stopRadar() }
            runBlocking { prefs.setDevelopmentAccess(false); prefs.setScreenReadingConsent(previousConsent) }
            shell(if(previousServices == "null") "settings delete secure enabled_accessibility_services" else "settings put secure enabled_accessibility_services $previousServices")
            shell(if(previousEnabled == "null") "settings delete secure accessibility_enabled" else "settings put secure accessibility_enabled $previousEnabled")
        }
    }
}
