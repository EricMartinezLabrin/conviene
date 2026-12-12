package com.fadetechs.conviene.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.provider.Settings
import androidx.core.net.toUri
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

internal fun batteryOptimizationEnabled(context: Context): Boolean =
    !context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

/** Opens settings for a user decision; never requests or changes the exemption automatically. */
internal fun openBatteryOptimizationSettings(context: Context): Boolean {
    val destinations = listOf(
        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri()),
    )
    for (intent in destinations) {
        try {
            context.startActivity(intent)
            return true
        } catch (_: ActivityNotFoundException) {
            // Some manufacturers omit the standard battery optimization screen.
        } catch (_: SecurityException) {
            // Fall back to the application's settings if the vendor protects this destination.
        }
    }
    return false
}

@Composable internal fun BatteryOptimizationAdvice(optimized: Boolean, settings: () -> Unit) {
    Column(Modifier.fillMaxWidth().testTag("battery_optimization_status"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(if (optimized) "Optimización de batería activa" else "Batería sin optimización",
            style = MaterialTheme.typography.titleSmall, color = if (optimized) AppColors.orange else AppColors.green)
        if (optimized) {
            Text("Android puede limitar Conviene en segundo plano. Te recomendamos quitar la optimización para reducir interrupciones del radar y del servicio de accesibilidad.",
                style = MaterialTheme.typography.bodySmall, color = AppColors.muted)
            Text("Busca Conviene en los ajustes de batería y elige No optimizar o Sin restricciones.",
                style = MaterialTheme.typography.bodySmall)
            OutlinedButton(settings, Modifier.testTag("battery_optimization_settings")) { Text("Revisar ajustes de batería") }
        }
    }
}
