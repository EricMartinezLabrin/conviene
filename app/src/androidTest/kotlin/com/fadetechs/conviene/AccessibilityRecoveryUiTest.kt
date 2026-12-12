package com.fadetechs.conviene

import android.Manifest
import android.app.UiAutomation
import android.content.ComponentName
import android.provider.Settings
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Configurator
import com.fadetechs.conviene.core.*
import com.fadetechs.conviene.service.OfferAccessibilityService
import com.fadetechs.conviene.ui.AppViewModel
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*

class AccessibilityRecoveryUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private lateinit var model: AppViewModel
    private var emulatorChecked = false
    private var originalServices: String? = null
    private var originalEnabled = 0

    private fun writeSettings(services: String?, enabled: Int) {
        val automation = instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        automation.adoptShellPermissionIdentity(Manifest.permission.WRITE_SECURE_SETTINGS)
        try {
            Settings.Secure.putString(compose.activity.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, services)
            Settings.Secure.putInt(compose.activity.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, enabled)
        } finally { automation.dropShellPermissionIdentity() }
    }
    private fun enableService(enabled: Boolean) {
        val expected = ComponentName(compose.activity, OfferAccessibilityService::class.java)
        val services = Settings.Secure.getString(compose.activity.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            .orEmpty().split(':').filter { it.isNotBlank() && ComponentName.unflattenFromString(it) != expected }.toMutableList()
        if (enabled) services += expected.flattenToString()
        writeSettings(services.joinToString(":"), if (services.isEmpty()) 0 else 1)
    }

    @Before fun prepare() {
        require(android.os.Build.FINGERPRINT.contains("generic") || android.os.Build.MODEL.contains("sdk")) { "Use an isolated emulator" }
        emulatorChecked = true
        // UI Automator otherwise suppresses real services, which would only test the saved toggle.
        Configurator.getInstance().setUiAutomationFlags(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        originalServices = Settings.Secure.getString(compose.activity.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        originalEnabled = Settings.Secure.getInt(compose.activity.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0)
        model = ViewModelProvider(compose.activity)[AppViewModel::class.java]
        model.stopRadar()
        enableService(false)
        UiDevice.getInstance(instrumentation).executeShellCommand("appops set ${compose.activity.packageName} SYSTEM_ALERT_WINDOW allow")
        runBlocking {
            model.prefs.bindAccount("accessibility-recovery-fixture", false)
            model.prefs.confirmAccountCountry(Country.MX)
            model.prefs.saveConfig(DriverConfig(configured = true, efficiency = 12.0, energyPrice = decimal("24"),
                maintenancePerKm = decimal("0.8"), yellowKm = decimal("6"), yellowHour = decimal("120"),
                greenKm = decimal("10"), greenHour = decimal("180"), dailyGoal = decimal("800")))
            model.prefs.setDevelopmentAccess(true)
            model.prefs.setScreenReadingConsent(true)
        }
        compose.waitUntil(10_000) { model.config.value.configured && model.entitlement.value.permitsAnalysis(System.currentTimeMillis()) && !model.radar.accessibilityConnected.value }
        compose.onNodeWithTag("nav_home").performClick()
    }

    @After fun restore() {
        if (!emulatorChecked) return
        if (::model.isInitialized) {
            model.stopRadar()
            runBlocking { model.prefs.setDevelopmentAccess(false); model.prefs.setScreenReadingConsent(false) }
        }
        enableService(false)
        writeSettings(originalServices, originalEnabled)
    }

    @Test fun revokedPermissionPromptsBeforePlayAndActualReconnectionClearsAdvice() {
        compose.onNodeWithText("Activa la accesibilidad de Conviene").assertIsDisplayed()
        compose.onNodeWithTag("radar_control").performScrollTo().performClick()
        compose.onNodeWithTag("accessibility_recovery_dialog").assertIsDisplayed()
        assertFalse(model.radar.active.value)
        assertFalse(model.radar.starting.value)
        compose.onNodeWithText("Ahora no").performClick()

        enableService(true)
        compose.waitUntil(10_000) { model.radar.accessibilityConnected.value }
        compose.onNodeWithTag("accessibility_recovery_advice").assertDoesNotExist()
        compose.onNodeWithTag("radar_control").performScrollTo().performClick()
        compose.waitUntil(10_000) { model.radar.active.value && !model.radar.starting.value }
        enableService(false)
        compose.waitUntil(10_000) { !model.radar.active.value && !model.radar.accessibilityConnected.value }
        compose.onNodeWithTag("accessibility_recovery_advice").assertExists()
    }

    @Test fun enabledButUnconnectedServiceAsksForRestartAndKeepsDisclosureFlow() {
        enableService(true)
        compose.waitUntil(10_000) { model.radar.accessibilityConnected.value }
        // Simulate Android retaining the toggle without a bound service. Native reconnect is tested above.
        compose.runOnIdle { model.radar.accessibilityConnected.value = false }
        compose.waitUntil(15_000) {
            compose.onAllNodesWithText("Reinicia la accesibilidad de Conviene").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("radar_control").performScrollTo().performClick()
        compose.onNodeWithTag("accessibility_recovery_dialog").assertIsDisplayed()
        compose.onNode(hasText("Revisar y reiniciar accesibilidad") and hasAnyAncestor(hasTestTag("accessibility_recovery_dialog"))).performClick()
        compose.onNodeWithText("Lectura mediante accesibilidad").assertIsDisplayed()
        assertFalse(model.radar.active.value)
        compose.onNodeWithText("No aceptar").performClick()
        compose.onNodeWithTag("accessibility_recovery_dialog").assertDoesNotExist()
    }
}
