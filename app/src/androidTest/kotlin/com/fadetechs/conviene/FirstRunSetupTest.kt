package com.fadetechs.conviene

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.fadetechs.conviene.core.*
import com.fadetechs.conviene.data.*
import com.fadetechs.conviene.ui.AppViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.*
import org.junit.Assert.*
import java.util.UUID

class FirstRunSetupTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    private lateinit var vm: AppViewModel
    private val subject="first-run-"+UUID.randomUUID()
    @Before fun prepare() {
        require(android.os.Build.FINGERPRINT.contains("generic") || android.os.Build.MODEL.contains("sdk")) {"Use an isolated emulator"}
        vm=ViewModelProvider(compose.activity)[AppViewModel::class.java]
        runBlocking {vm.prefs.bindAccount(subject,false);vm.prefs.confirmAccountCountry(Country.MX)}
        compose.waitUntil(10_000){runBlocking {vm.prefs.initialSetupProgress.first().owner==accountOwner(subject)}}
        compose.onNodeWithTag("first_run_setup").assertIsDisplayed()
    }
    private fun click(tag: String){compose.onNodeWithTag(tag).performScrollTo().performClick()}
    private fun field(label: String,value: String){compose.onNode(hasText(label)).performScrollTo().performTextReplacement(value)}
    private fun stage(expected: InitialSetupStage){compose.waitUntil(5_000){runBlocking {vm.prefs.initialSetupProgress.first().stage==expected}};compose.waitForIdle()}
    @Test fun newAccountOnlyNeedsSignalsAndPermissionsAndDoesNotRepeatAfterRecreation() {
        stage(InitialSetupStage.SIGNALS)
        compose.onNodeWithText("Vehículo y Combustible").assertDoesNotExist()
        compose.onNodeWithText("Mantenimiento y Comisiones").assertDoesNotExist()
        compose.onNodeWithText("Meta Diaria").assertDoesNotExist()
        click("setup_next");stage(InitialSetupStage.SIGNALS)
        field("Verde /km","10");field("Verde /hora","200")
        field("Ámbar /km","8");field("Ámbar /hora","160")
        click("setup_next")
        stage(InitialSetupStage.PERMISSIONS)
        val saved=runBlocking {vm.prefs.config.first()}
        assertTrue(saved.configured);assertEquals(decimal("0"),saved.energyPrice)
        assertEquals(0.0,saved.efficiency,0.0)
        assertEquals(decimal("0"),saved.dailyGoal)
        assertFalse(vm.radar.active.value)
        UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).takeScreenshot(java.io.File(compose.activity.getExternalFilesDir(null),"first-run-permissions.png"))
        // Completing setup must not grant accessibility, paid access or start the radar.
        click("setup_permissions_next");stage(InitialSetupStage.COMPLETE)
        compose.onNodeWithTag("first_run_setup").assertDoesNotExist()
        compose.onNodeWithTag("nav_home").assertIsDisplayed()
        assertFalse(vm.radar.active.value)
        compose.activityRule.scenario.recreate()
        compose.onNodeWithTag("first_run_setup").assertDoesNotExist()
        compose.onNodeWithTag("nav_home").assertIsDisplayed()
    }

    @Test fun returnsToSavedStepAndRetainsDraftAcrossBackAndActivityRecreation() {
        stage(InitialSetupStage.SIGNALS)
        field("Verde /km","15")
        compose.activityRule.scenario.recreate()
        stage(InitialSetupStage.SIGNALS)
        compose.onNode(hasText("Verde /km")).performScrollTo().assertTextContains("15")
        assertFalse(runBlocking {vm.prefs.config.first().configured})
    }

    @Test fun existingConfiguredProfileSkipsTourAndIncompleteCheckpointIsNotSkipped() = runBlocking {
        val config=DriverConfig(configured=true,efficiency=12.0,energyPrice=decimal("24"),maintenancePerKm=decimal("0.8"),
            yellowKm=decimal("8"),yellowHour=decimal("160"),greenKm=decimal("10"),greenHour=decimal("200"),dailyGoal=decimal("800"))
        vm.prefs.saveConfig(config)
        assertEquals(InitialSetupStage.COMPLETE,vm.prefs.initialSetupProgress.first().stage)
        vm.prefs.saveInitialSetupStage(InitialSetupStage.PERMISSIONS)
        assertEquals(InitialSetupStage.PERMISSIONS,vm.prefs.initialSetupProgress.first().stage)
        assertEquals(config,vm.prefs.config.first())
    }

    @Test fun checkpointsAreAccountScopedAndOldOwnerCannotChangeAnotherAccount() = runBlocking {
        val owner=accountOwner(subject)
        vm.prefs.saveInitialSetupStage(InitialSetupStage.VEHICLE)
        vm.prefs.bindAccount(subject+"-other",false)
        assertEquals(InitialSetupStage.SIGNALS,vm.prefs.initialSetupProgress.first().stage)
        try {
            withContext(OwnerScope(owner)){vm.prefs.saveInitialSetupStage(InitialSetupStage.COSTS)}
            fail("A stale setup action must not write to the newly selected account")
        } catch (_: IllegalArgumentException) { }
        vm.prefs.bindAccount(subject,false)
        assertEquals(InitialSetupStage.SIGNALS,vm.prefs.initialSetupProgress.first().stage)
        try {vm.prefs.saveInitialSetupStage(InitialSetupStage.COMPLETE);fail("Missing required config")} catch (_: IllegalArgumentException) { }
    }
}
