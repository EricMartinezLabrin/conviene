package com.fadetechs.conviene

import android.graphics.Color
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import com.fadetechs.conviene.core.Level
import org.junit.Assert.assertTrue

/** Sample inside the panel's lower padding, away from its colored border and text. */
internal fun assertVerdictFill(device: UiDevice, selector: BySelector, level: Level) {
    val bounds = device.findObject(selector).visibleBounds
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val density = instrumentation.targetContext.resources.displayMetrics.density
    val bitmap = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
    try {
        val pixel = bitmap.getPixel(bounds.centerX(), bounds.bottom - (8 * density).toInt())
        val r = Color.red(pixel); val g = Color.green(pixel); val b = Color.blue(pixel)
        val matches = when(level) {
            Level.HIGH -> g > r * 2 && g > b * 1.2
            Level.LOW -> r > g * 2 && r > b * 2
            Level.MEDIUM -> r > 170 && g > 120 && b < 100
            Level.UNKNOWN -> true
        }
        assertTrue("Expected $level panel fill, got ${Integer.toHexString(pixel)}", matches)
    } finally { bitmap.recycle() }
}
