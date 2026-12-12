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
    private fun vehicle(){field("Rendimiento (km/L)","12");field("Precio energía (MXN/L)","24");click("setup_next");stage(InitialSetupStage.COSTS)}

    @Test fun newAccountCompletesRequiredDataCanDeclinePermissionsAndDoesNotRepeatAfterRecreation() {
        click("setup_begin");stage(InitialSetupStage.VEHICLE)
        click("setup_next");stage(InitialSetupStage.VEHICLE)
        compose.onNodeWithText("Completa el rendimiento y el precio de energía con valores mayores que cero").assertExists()
        vehicle()
        field("Mantenimiento /km","0.8")
        Platform.entries.forEach {click("setup_basis_${it.name}_DRIVER_PAYMENT")}
        click("setup_next");stage(InitialSetupStage.GOAL)
        field("Ganancia libre diaria (MXN)","800");field("Horas diarias","6")
        click("setup_next");stage(InitialSetupStage.SIGNALS)
        field("Verde /km","10");field("Verde /hora","200")
        field("Ámbar /km","8");field("Ámbar /hora","160")
        click("setup_next")
        compose.onNodeWithText("Guardar cambios").performClick()
        stage(InitialSetupStage.PERMISSIONS)
        val saved=runBlocking {vm.prefs.config.first()}
        assertTrue(saved.configured);assertEquals(decimal("24"),saved.energyPrice)
        assertEquals(decimal("0.8"),saved.maintenancePerKm)
        assertEquals(decimal("800"),saved.dailyGoal)
        assertFalse(vm.radar.active.value)
        // Completing the tour must not grant accessibility, purchase access or start the radar.
        click("setup_permissions_next");stage(InitialSetupStage.TOUR)
        compose.onNodeWithText("Conoce tu app").assertIsDisplayed()
        UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).takeScreenshot(java.io.File(compose.activity.getExternalFilesDir(null),"first-run-tour.png"))
        click("setup_finish");stage(InitialSetupStage.COMPLETE)
        compose.onNodeWithTag("first_run_setup").assertDoesNotExist()
        compose.onNodeWithTag("nav_home").assertIsDisplayed()
        assertFalse(vm.radar.active.value)
        compose.activityRule.scenario.recreate()
        compose.onNodeWithTag("first_run_setup").assertDoesNotExist()
        compose.onNodeWithTag("nav_home").assertIsDisplayed()
    }

    @Test fun returnsToSavedStepAndRetainsDraftAcrossBackAndActivityRecreation() {
        click("setup_begin");stage(InitialSetupStage.VEHICLE);vehicle()
        field("Mantenimiento /km","1.5")
        click("setup_back");stage(InitialSetupStage.VEHICLE)
        click("setup_next");stage(InitialSetupStage.COSTS)
        compose.activityRule.scenario.recreate()
        stage(InitialSetupStage.COSTS)
        compose.onNode(hasText("Mantenimiento /km")).performScrollTo().assertTextContains("1.5")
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
        assertEquals(InitialSetupStage.WELCOME,vm.prefs.initialSetupProgress.first().stage)
        try {
            withContext(OwnerScope(owner)){vm.prefs.saveInitialSetupStage(InitialSetupStage.COSTS)}
            fail("A stale setup action must not write to the newly selected account")
        } catch (_: IllegalArgumentException) { }
        vm.prefs.bindAccount(subject,false)
        assertEquals(InitialSetupStage.VEHICLE,vm.prefs.initialSetupProgress.first().stage)
        try {vm.prefs.saveInitialSetupStage(InitialSetupStage.COMPLETE);fail("Missing required config")} catch (_: IllegalArgumentException) { }
    }
}
