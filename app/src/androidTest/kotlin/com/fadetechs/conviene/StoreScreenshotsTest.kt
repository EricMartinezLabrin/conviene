package com.fadetechs.conviene

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.fadetechs.conviene.core.DriverConfig
import com.fadetechs.conviene.core.decimal
import com.fadetechs.conviene.data.Preferences
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Local, offline fixture for store captures. Run only on an explicitly selected isolated emulator. */
@RunWith(AndroidJUnit4::class)
class StoreScreenshotsTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun captureAtCurrentDisplaySize() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        require(android.os.Build.FINGERPRINT.contains("generic") || android.os.Build.MODEL.contains("sdk")) {
            "Store captures must run on an isolated emulator"
        }
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        runBlocking {
            val prefs = Preferences(context)
            prefs.bindAccount("store-preview-offline", false)
            prefs.saveConfig(DriverConfig(energyPrice = decimal("24"), efficiency = 12.0,
                maintenancePerKm = decimal("0.8"), yellowKm = decimal("6"), yellowHour = decimal("120"),
                greenKm = decimal("10"), greenHour = decimal("180"), dailyGoal = decimal("800"), configured = true))
        }
        compose.waitUntil(20_000) { compose.onAllNodesWithTag("nav_home").fetchSemanticsNodes().isNotEmpty() }
        val page = InstrumentationRegistry.getArguments().getString("capturePage") ?: "home"
        require(page in setOf("home", "history", "settings", "market"))
        compose.onNodeWithTag("nav_$page").performClick()
        compose.waitForIdle()
        val name = InstrumentationRegistry.getArguments().getString("captureName") ?: "store-preview"
        require(name.matches(Regex("[a-z0-9-]+")))
        val file = File(context.getExternalFilesDir(null), "$name.png")
        check(UiDevice.getInstance(instrumentation).takeScreenshot(file)) { "Screenshot failed" }
    }
}
