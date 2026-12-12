package com.fadetechs.conviene.service

import android.content.ComponentName
import android.content.Context
import android.provider.Settings

fun accessibilityEnabled(context: Context): Boolean {
    if (Settings.Secure.getInt(context.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0) != 1) return false
    val expected = ComponentName(context, OfferAccessibilityService::class.java)
    return Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        ?.split(':')?.any { ComponentName.unflattenFromString(it) == expected } == true
}

internal enum class AccessibilityHealth { DISABLED, CONNECTING, READY, RESTART_REQUIRED }

/** No offer/event timeout: an idle but connected accessibility service is healthy. */
internal fun accessibilityHealth(enabled: Boolean, connected: Boolean, now: Long, checkStartedAt: Long): AccessibilityHealth = when {
    !enabled -> AccessibilityHealth.DISABLED
    connected -> AccessibilityHealth.READY
    now - checkStartedAt < 10_000 -> AccessibilityHealth.CONNECTING
    else -> AccessibilityHealth.RESTART_REQUIRED
}
