package com.fadetechs.conviene

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.fadetechs.conviene.core.*
import com.fadetechs.conviene.ui.AppViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class RadarStartupUiTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    @org.junit.Before fun allowRealAccessibilityBinding() {
        androidx.test.uiautomator.Configurator.getInstance().setUiAutomationFlags(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
    }
    @Test fun playWithUnverifiableAccessShowsRetryAndDoesNotOfferAnotherPurchase() {
        require(android.os.Build.FINGERPRINT.contains("generic") || android.os.Build.MODEL.contains("sdk")) { "Use an isolated emulator" }
        val model=ViewModelProvider(compose.activity)[AppViewModel::class.java]
        runBlocking {
            model.prefs.bindAccount("radar-upgrade-ui-fixture",false)
            model.prefs.confirmAccountCountry(Country.MX)
            model.prefs.saveConfig(DriverConfig(configured=true,energyPrice=decimal("24"),efficiency=12.0,
                maintenancePerKm=decimal("0.8"),yellowKm=decimal("6"),yellowHour=decimal("120"),
                greenKm=decimal("10"),greenHour=decimal("180"),dailyGoal=decimal("800")))
            model.prefs.setDevelopmentAccess(false)
            model.prefs.saveEntitlement(Entitlement())
        }
        try {
            compose.waitUntil(10_000) { model.config.value.configured && !model.entitlement.value.permitsAnalysis(System.currentTimeMillis()) }
            compose.onNodeWithTag("nav_home").performClick()
            repeat(2) {
                compose.onNodeWithTag("radar_control").performScrollTo().performClick()
                compose.waitUntil(10_000) { !model.checkingAccess.value && model.error.value!=null }
                compose.onNodeWithTag("premium_sheet").assertDoesNotExist()
                compose.onNodeWithText("No se pudo comprobar el acceso de tu cuenta. Revisa tu conexión y vuelve a iniciar el radar.").assertIsDisplayed()
                assertFalse(model.radar.active.value)
                assertFalse(model.radar.starting.value)
                compose.onNodeWithText("Entendido").performClick()
                compose.onNodeWithTag("premium_sheet").assertDoesNotExist()
            }
        } finally { model.stopRadar() }
    }

    @Test fun startingShiftAlsoStartsRadarAndKeepsOneOpenShift() {
        require(android.os.Build.FINGERPRINT.contains("generic") || android.os.Build.MODEL.contains("sdk")) { "Use an isolated emulator" }
        val device=UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        val model=ViewModelProvider(compose.activity)[AppViewModel::class.java]
        device.executeShellCommand("appops set com.fadetechs.conviene SYSTEM_ALERT_WINDOW allow")
        device.executeShellCommand("settings put secure enabled_accessibility_services com.fadetechs.conviene/com.fadetechs.conviene.service.OfferAccessibilityService")
        device.executeShellCommand("settings put secure accessibility_enabled 1")
        runBlocking {
            model.prefs.bindAccount("shift-start-ui-fixture",false)
            model.repository.clear()
            model.prefs.confirmAccountCountry(Country.MX)
            model.prefs.saveConfig(DriverConfig(yellowKm=decimal("6"),yellowHour=decimal("120"),greenKm=decimal("10"),greenHour=decimal("180")))
            model.prefs.setDevelopmentAccess(false)
            val now=System.currentTimeMillis()
            model.prefs.saveManualAccess(Entitlement(true,now+90*86_400_000L,now,"MANUAL_ACTIVE"),com.fadetechs.conviene.data.accountOwner("shift-start-ui-fixture"))
            model.prefs.setScreenReadingConsent(true)
        }
        try {
            compose.waitUntil(15000) { model.config.value.configured && model.entitlement.value.permitsAnalysis(System.currentTimeMillis()) }
            compose.onNodeWithTag("nav_home").performClick()
            compose.onNodeWithTag("shift_control").performScrollTo().performClick()
            compose.waitUntil(10000) { model.radar.active.value && !model.radar.starting.value && model.ledger.value.shifts.size==1 }
            assertNull(model.ledger.value.shifts.single().endedAt)
        } finally {
            model.stopRadar()
            runBlocking {
                model.repository.clear();model.prefs.setDevelopmentAccess(false);model.prefs.setScreenReadingConsent(false)
                model.prefs.saveManualAccess(Entitlement(),com.fadetechs.conviene.data.accountOwner("shift-start-ui-fixture"))
            }
            device.executeShellCommand("settings put secure enabled_accessibility_services ''")
            device.executeShellCommand("settings put secure accessibility_enabled 0")
        }
    }

    @Test fun radarStartsAfterSimulationSurvivesBackgroundAndStopsWhenConsentIsRevoked() {
        require(android.os.Build.FINGERPRINT.contains("generic") || android.os.Build.MODEL.contains("sdk")) { "Use an isolated emulator" }
        val device=UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        val model=ViewModelProvider(compose.activity)[AppViewModel::class.java]
        device.executeShellCommand("appops set com.fadetechs.conviene SYSTEM_ALERT_WINDOW allow")
        device.executeShellCommand("settings put secure enabled_accessibility_services com.fadetechs.conviene/com.fadetechs.conviene.service.OfferAccessibilityService")
        device.executeShellCommand("settings put secure accessibility_enabled 1")
        runBlocking {
            model.prefs.bindAccount("radar-service-fixture",false)
            model.prefs.confirmAccountCountry(Country.MX)
            model.prefs.saveConfig(DriverConfig(yellowKm=decimal("6"),yellowHour=decimal("120"),greenKm=decimal("10"),greenHour=decimal("180")))
            model.prefs.setDevelopmentAccess(true)
            model.prefs.setScreenReadingConsent(true)
        }
        try {
            compose.waitUntil(15000) { model.config.value.configured && model.entitlement.value.permitsAnalysis(System.currentTimeMillis()) }
            compose.onNodeWithTag("nav_home").performClick()
            compose.onNodeWithText("Probar tarjeta flotante (Simular oferta)").performScrollTo().performClick()
            compose.waitUntil(10000) { model.radar.evaluations.value.any { it.evaluation.offer.simulated } && !model.radar.starting.value }
            repeat(3) {
                compose.onNodeWithTag("radar_control").performScrollTo().performClick()
                compose.waitUntil(10000) { model.radar.active.value && !model.radar.starting.value }
                compose.waitUntil(10000) { compose.onAllNodesWithText("Radar escuchando").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText("Radar escuchando").performScrollTo().assertIsDisplayed()
                if(it==0) {
                    device.pressHome()
                    Thread.sleep(2000)
                    assertTrue("Leaving the activity must not stop the foreground session",model.radar.active.value)
                    // Resume the existing task without launching a second Activity or bypassing Scenario's lifecycle.
                    compose.activity.getSystemService(android.app.ActivityManager::class.java).appTasks.single().moveToFront()
                    compose.waitForIdle()
                }
                if(it<2) {
                    compose.onNodeWithTag("radar_control").performScrollTo().performClick()
                    compose.waitUntil(10000) { !model.radar.active.value }
                }
            }
            runBlocking { model.prefs.setScreenReadingConsent(false) }
            compose.waitUntil(10000) { !model.radar.active.value }
            assertTrue(model.radar.message.value.contains("aviso"))
            compose.onNodeWithText("Radar en pausa").performScrollTo().assertIsDisplayed()
            compose.onNodeWithTag("radar_control").performScrollTo().performClick()
            compose.onNodeWithTag("accessibility_recovery_dialog").assertIsDisplayed()
            assertFalse(model.radar.active.value)
            assertFalse(model.radar.starting.value)
            assertNull(model.error.value)
        } catch(failure:Throwable) {
            println("RADAR_FIXTURE active=${model.radar.active.value} starting=${model.radar.starting.value} message=${model.radar.message.value} error=${model.error.value} lifecycle=${compose.activity.lifecycle.currentState} activeCollectors=${model.radar.active.subscriptionCount.value} messageCollectors=${model.radar.message.subscriptionCount.value}")
            runCatching { println(compose.onRoot(useUnmergedTree=true).printToString(maxDepth=5)) }
            device.takeScreenshot(java.io.File(compose.activity.getExternalFilesDir(null),"radar-start-failure.png"))
            throw failure
        } finally {
            model.stopRadar()
            runBlocking {model.prefs.setDevelopmentAccess(false);model.prefs.setScreenReadingConsent(false)}
            device.executeShellCommand("settings put secure enabled_accessibility_services ''")
            device.executeShellCommand("settings put secure accessibility_enabled 0")
        }
    }
}
