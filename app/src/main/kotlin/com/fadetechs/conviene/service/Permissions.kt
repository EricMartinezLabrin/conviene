package com.fadetechs.conviene.service

import android.content.ComponentName
import android.content.Context
import android.provider.Settings

fun accessibilityEnabled(context: Context): Boolean {
    val expected = ComponentName(context, OfferAccessibilityService::class.java)
    return Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        ?.split(':')?.any { ComponentName.unflattenFromString(it) == expected } == true
}
