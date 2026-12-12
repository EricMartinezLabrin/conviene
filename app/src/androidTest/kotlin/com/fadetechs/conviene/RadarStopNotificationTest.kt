package com.fadetechs.conviene

import android.app.Notification
import android.app.NotificationManager
import android.app.UiAutomation
import android.content.Context
import android.os.Process
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import com.fadetechs.conviene.core.*
import com.fadetechs.conviene.data.accountOwner
import com.fadetechs.conviene.service.RadarStopNotifications
import com.fadetechs.conviene.ui.AppViewModel
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*

class RadarStopNotificationTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    private lateinit var vm: AppViewModel
    private lateinit var alerts: RadarStopNotifications
    private val subject="radar-stop-notification-fixture"
    private val device get()=UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val manager get()=compose.activity.getSystemService(NotificationManager::class.java)
    private var emulatorChecked=false
    @Before fun prepare() {
        require(android.os.Build.FINGERPRINT.contains("generic") || android.os.Build.MODEL.contains("sdk")){"Use an isolated emulator"}
        emulatorChecked=true
        Configurator.getInstance().setUiAutomationFlags(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        vm=ViewModelProvider(compose.activity)[AppViewModel::class.java]
        vm.stopRadar()
        alerts=RadarStopNotifications(compose.activity).also {it.forget()}
        device.executeShellCommand("pm grant ${compose.activity.packageName} android.permission.POST_NOTIFICATIONS")
        device.executeShellCommand("appops set ${compose.activity.packageName} SYSTEM_ALERT_WINDOW allow")
        device.executeShellCommand("settings put secure enabled_accessibility_services ${compose.activity.packageName}/com.fadetechs.conviene.service.OfferAccessibilityService")
        device.executeShellCommand("settings put secure accessibility_enabled 1")
        runBlocking {
            vm.prefs.bindAccount(subject,false)
            vm.prefs.confirmAccountCountry(Country.MX)
            vm.prefs.saveConfig(DriverConfig(configured=true,efficiency=12.0,energyPrice=decimal("24"),maintenancePerKm=decimal("0.8"),
                yellowKm=decimal("8"),yellowHour=decimal("160"),greenKm=decimal("10"),greenHour=decimal("200"),dailyGoal=decimal("800")))
            vm.prefs.setDevelopmentAccess(true);vm.prefs.setScreenReadingConsent(true)
        }
        compose.waitUntil(10_000){vm.config.value.configured&&vm.entitlement.value.permitsAnalysis(System.currentTimeMillis())&&vm.radar.accessibilityConnected.value}
        compose.onNodeWithTag("nav_home").performClick()
    }
    @After fun cleanup() {
        if(!emulatorChecked)return
        if(::vm.isInitialized){vm.stopRadar();runBlocking{vm.prefs.setDevelopmentAccess(false);vm.prefs.setScreenReadingConsent(false)}}
        if(::alerts.isInitialized)alerts.forget()
        device.executeShellCommand("settings put secure enabled_accessibility_services ''")
        device.executeShellCommand("settings put secure accessibility_enabled 0")
    }
    private fun start() {
        compose.onNodeWithTag("radar_control").performScrollTo().performClick()
        compose.waitUntil(10_000){vm.radar.active.value&&!vm.radar.starting.value}
    }
    private fun awaitAlert(): Notification {
        compose.waitUntil(5_000){manager.activeNotifications.any{it.id==RadarStopNotifications.ID}}
        return manager.activeNotifications.single{it.id==RadarStopNotifications.ID}.notification
    }
    @Test fun lostAccessibilityPostsReasonAndNotificationReturnsToPlayWithoutAutoStarting() {
        start()
        compose.onNodeWithTag("nav_history").performClick()
        device.executeShellCommand("settings put secure enabled_accessibility_services ''")
        device.executeShellCommand("settings put secure accessibility_enabled 0")
        val notification=awaitAlert()
        assertEquals("El radar de Conviene se apagó",notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        assertTrue(notification.extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString().contains("accesibilidad",ignoreCase=true))
        assertFalse(vm.radar.active.value)
        assertEquals(1,manager.activeNotifications.count{it.id==RadarStopNotifications.ID})
        notification.contentIntent.send()
        compose.onNodeWithTag("nav_home").assertIsSelected()
        compose.onNodeWithTag("radar_control").assertIsDisplayed()
        assertFalse(vm.radar.active.value)
        assertFalse(vm.radar.starting.value)
        compose.onNodeWithTag("nav_history").performClick()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithTag("nav_history").assertIsSelected()
    }
    @Test fun explicitStopDoesNotWarnAndDoesNotLeaveAnInterruptedSession() {
        start()
        compose.onNodeWithTag("radar_control").performScrollTo().performClick()
        compose.waitUntil(5_000){!vm.radar.active.value&&manager.activeNotifications.none{it.id==100}}
        assertTrue(manager.activeNotifications.none{it.id==RadarStopNotifications.ID})
        assertNull(alerts.recover(accountOwner(subject),serviceRestart=true))
    }
    @Test fun previousProcessRecoveryIsDeduplicatedAndBoundToTheOriginalAccount() {
        val owner=accountOwner(subject)
        alerts.started(owner)
        assertNull(alerts.recover(owner)) // The current process must not report its own running session as lost.
        compose.activity.getSharedPreferences("radar_running_session",Context.MODE_PRIVATE).edit().putInt("pid",Process.myPid()+100_000).commit()
        val reason=alerts.recover(owner)
        assertNotNull(reason)
        assertTrue(reason!!.contains("Android no informó la causa"))
        awaitAlert()
        assertNull(alerts.recover(owner))
        assertFalse(vm.radar.active.value)
        alerts.started(owner)
        assertNull(alerts.recover("another-account"))
        assertTrue(manager.activeNotifications.none{it.id==RadarStopNotifications.ID})
        assertNull(alerts.recover(owner))
    }
}
