package com.fadetechs.conviene

import android.os.PowerManager
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.fadetechs.conviene.core.*
import com.fadetechs.conviene.ui.AppViewModel
import com.fadetechs.conviene.ui.batteryOptimizationEnabled
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*

/** Changes only this test app's Doze exemption, on an explicitly selected emulator. */
class BatteryOptimizationUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val device get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private var originallyIgnored = false
    private var emulatorChecked = false
    private lateinit var model: AppViewModel

    @Before fun prepare() {
        require(android.os.Build.FINGERPRINT.contains("generic") || android.os.Build.MODEL.contains("sdk")) { "Use an isolated emulator" }
        emulatorChecked = true
        originallyIgnored = compose.activity.getSystemService(PowerManager::class.java)
            .isIgnoringBatteryOptimizations(compose.activity.packageName)
        model = ViewModelProvider(compose.activity)[AppViewModel::class.java]
        runBlocking {
            model.prefs.bindAccount("battery-ui-fixture", false)
            model.prefs.confirmAccountCountry(Country.MX)
            model.prefs.saveConfig(DriverConfig(configured = true, efficiency = 12.0, energyPrice = decimal("24"),
                maintenancePerKm = decimal("0.8"), yellowKm = decimal("6"), yellowHour = decimal("120"),
                greenKm = decimal("10"), greenHour = decimal("180"), dailyGoal = decimal("800")))
        }
        compose.waitUntil(10_000) { model.config.value.configured }
        compose.onNodeWithTag("nav_home").performClick()
        changeExemption(false)
    }

    @After fun restore() {
        if (!emulatorChecked) return
        device.executeShellCommand("dumpsys deviceidle whitelist ${if (originallyIgnored) "+" else "-"}${compose.activity.packageName}")
        if (::model.isInitialized) model.stopRadar()
    }

    private fun changeExemption(ignored: Boolean) {
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        device.executeShellCommand("dumpsys deviceidle whitelist ${if (ignored) "+" else "-"}${compose.activity.packageName}")
        compose.waitUntil(5_000) { batteryOptimizationEnabled(compose.activity) != ignored }
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    }

    @Test fun detectsOptimizationAndRefreshesAdviceAfterReturningFromSettings() {
        compose.onNodeWithText("Optimización de batería activa").assertIsDisplayed()
        compose.onNodeWithTag("battery_optimization_settings").performScrollTo().assertIsDisplayed()
        device.takeScreenshot(java.io.File(compose.activity.getExternalFilesDir(null), "battery-optimization-warning.png"))
        assertFalse(model.radar.active.value)

        changeExemption(true)
        compose.onNodeWithTag("battery_optimization_settings").assertDoesNotExist()
        compose.onNodeWithTag("permissions_entry").performScrollTo().performClick()
        compose.onNodeWithText("Batería sin optimización").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("battery_optimization_settings").assertDoesNotExist()
        device.pressBack()

        changeExemption(false)
        compose.onNodeWithText("Optimización de batería activa").assertIsDisplayed()
    }

    @Test fun opensAndroidSettingsWithoutGrantingExemptionOrStartingRadar() {
        compose.onNodeWithTag("battery_optimization_settings").performScrollTo().performClick()
        assertTrue(device.wait(Until.hasObject(By.pkg("com.android.settings").depth(0)), 5_000))
        assertTrue(batteryOptimizationEnabled(compose.activity))
        assertFalse(model.radar.active.value)
        device.pressBack()
        compose.onNodeWithTag("battery_optimization_settings").assertExists()
    }
}
