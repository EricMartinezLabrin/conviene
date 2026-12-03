package com.fadetechs.conviene

import android.app.Activity
import android.app.Instrumentation
import android.content.IntentFilter
import android.media.projection.MediaProjectionManager
import android.provider.Settings
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.fadetechs.conviene.data.Preferences
import com.fadetechs.conviene.ui.AppViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScreenReadingDisclosureTest {
    @org.junit.Before fun bindFixtureAccount() {
        kotlinx.coroutines.runBlocking {
            com.fadetechs.conviene.data.Preferences(androidx.test.core.app.ApplicationProvider.getApplicationContext()).bindAccount("instrumentation-driver", false)
        }
    }
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun accessibilitySettingsOpenOnlyAfterAffirmativeConsent() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val prefs = Preferences(compose.activity)
        val previousConsent = runBlocking { prefs.screenReadingConsent.first() }
        runBlocking { prefs.setScreenReadingConsent(false) }
        // Block the system screen so this test never changes a device's accessibility settings.
        val monitor = instrumentation.addMonitor(
            IntentFilter(Settings.ACTION_ACCESSIBILITY_SETTINGS),
            Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null),
            true,
        )
        try {
            compose.onNodeWithText("Permisos").performScrollTo().performClick()
            fun request() = compose.onNodeWithText("Accesibilidad:", substring = true).performScrollTo().performClick()
            request()
            compose.onNodeWithText("Lectura mediante accesibilidad").assertIsDisplayed()
            assertEquals(0, monitor.hits)
            compose.onNodeWithText("No aceptar").performClick()
            compose.onNodeWithText("Lectura mediante accesibilidad").assertDoesNotExist()
            assertEquals(0, monitor.hits)
            assertFalse(runBlocking { prefs.screenReadingConsent.first() })

            request()
            compose.onNodeWithText("Aceptar y continuar").performClick()
            compose.waitUntil(5_000) { monitor.hits == 1 }
            assertTrue(runBlocking { Preferences(compose.activity).screenReadingConsent.first() })
        } finally {
            instrumentation.removeMonitor(monitor)
            runBlocking { prefs.setScreenReadingConsent(previousConsent) }
        }
    }

    @Test fun screenCaptureAuthorizationOpensOnlyAfterAffirmativeConsent() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val prefs = Preferences(compose.activity)
        val previousConsent = runBlocking { prefs.screenReadingConsent.first() }
        runBlocking { prefs.setScreenReadingConsent(true) }
        lateinit var vm: AppViewModel
        compose.runOnIdle {
            vm = ViewModelProvider(compose.activity)[AppViewModel::class.java]
            // Only expose the session button; no radar service or screen reader is started.
            vm.radar.active.value = true
        }
        val manager = compose.activity.getSystemService(MediaProjectionManager::class.java)
        // AOSP uses an explicit component with no action for this authorization Intent.
        val monitor = instrumentation.addMonitor(
            requireNotNull(manager.createScreenCaptureIntent().component).className,
            Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null),
            true,
        )
        try {
            compose.onNodeWithText("Permisos").performScrollTo().performClick()
            fun request() = compose.onNodeWithText("Autorizar sesión OCR").performScrollTo().performClick()
            request()
            compose.onNodeWithText("Captura de pantalla para OCR").assertIsDisplayed()
            assertEquals(0, monitor.hits)
            compose.onNodeWithText("No aceptar").performClick()
            compose.onNodeWithText("Captura de pantalla para OCR").assertDoesNotExist()
            assertEquals(0, monitor.hits)

            request()
            compose.onNodeWithText("Aceptar y continuar").performClick()
            compose.waitUntil(5_000) { monitor.hits == 1 }
        } finally {
            instrumentation.removeMonitor(monitor)
            compose.runOnIdle { vm.stopRadar() }
            runBlocking { prefs.setScreenReadingConsent(previousConsent) }
        }
    }

    @Test fun consentCanBeWithdrawnFromHomeAndStopsTheRadar() {
        val prefs = Preferences(compose.activity)
        val previousConsent = runBlocking { prefs.screenReadingConsent.first() }
        runBlocking { prefs.setScreenReadingConsent(true) }
        lateinit var vm: AppViewModel
        compose.runOnIdle {
            vm = ViewModelProvider(compose.activity)[AppViewModel::class.java]
            // Only the in-memory flag: no service or screen reader is started by this test.
            vm.radar.active.value = true
        }
        try {
            compose.onNodeWithText("Permisos").performScrollTo().performClick()
            compose.waitUntil(5_000) { compose.onAllNodesWithTag("revoke_screen_reading").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("revoke_screen_reading").performScrollTo().performClick()
            compose.waitUntil(5_000) { !vm.radar.active.value && !runBlocking { prefs.screenReadingConsent.first() } }
            compose.waitUntil(5_000) { compose.onAllNodesWithTag("revoke_screen_reading").fetchSemanticsNodes().isEmpty() }
            compose.onNodeWithText("Aviso de lectura pendiente", substring = true).performScrollTo().assertIsDisplayed()
            assertTrue(vm.radar.message.value.startsWith("Consentimiento retirado"))
        } finally {
            compose.runOnIdle { vm.stopRadar() }
            runBlocking { prefs.setScreenReadingConsent(previousConsent) }
        }
    }

    @Test fun privacyPolicyEntryIsReachableFromSettingsAndPremium() {
        val tag = if (BuildConfig.PRIVACY_POLICY_URL.startsWith("https://")) "privacy_policy" else "privacy_policy_missing"
        for (tab in listOf("nav_settings", "nav_premium")) {
            compose.onNodeWithTag(tab).performClick()
            compose.onNodeWithTag(tag).performScrollTo().assertIsDisplayed()
        }
    }
}
