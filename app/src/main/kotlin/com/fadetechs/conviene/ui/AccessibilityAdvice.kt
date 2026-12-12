package com.fadetechs.conviene.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.fadetechs.conviene.service.AccessibilityHealth

private val AccessibilityHealth.title: String get() = when (this) {
    AccessibilityHealth.DISABLED -> "Activa la accesibilidad de Conviene"
    AccessibilityHealth.CONNECTING -> "Comprobando accesibilidad"
    AccessibilityHealth.READY -> "Accesibilidad conectada"
    AccessibilityHealth.RESTART_REQUIRED -> "Reinicia la accesibilidad de Conviene"
}
private val AccessibilityHealth.instructions: String get() = when (this) {
    AccessibilityHealth.DISABLED -> "El permiso está desactivado. Abre Accesibilidad en Ajustes de Android y activa el servicio de Conviene. Después regresa e inicia el radar."
    AccessibilityHealth.CONNECTING -> "Android todavía está conectando el servicio. Espera unos segundos. Si no se conecta, revisa Conviene en los ajustes de Accesibilidad."
    AccessibilityHealth.READY -> "El servicio está conectado. Si falta el aviso de lectura, acéptalo antes de iniciar el radar."
    AccessibilityHealth.RESTART_REQUIRED -> "El permiso figura activado, pero el servicio no está conectado. En Accesibilidad, desactiva Conviene y vuelve a activarlo. Después regresa e inicia el radar."
}
private val AccessibilityHealth.action: String get() =
    if (this == AccessibilityHealth.RESTART_REQUIRED) "Revisar y reiniciar accesibilidad" else "Revisar accesibilidad"

@Composable internal fun AccessibilityAdvice(health: AccessibilityHealth, settings: () -> Unit) {
    Column(Modifier.fillMaxWidth().testTag("accessibility_recovery_advice"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(health.title, style = MaterialTheme.typography.titleSmall, color = AppColors.orange)
        Text(health.instructions, style = MaterialTheme.typography.bodySmall, color = AppColors.muted)
        OutlinedButton(settings, Modifier.testTag("accessibility_recovery_settings")) { Text(health.action) }
    }
}

@Composable internal fun AccessibilityRecoveryDialog(health: AccessibilityHealth, settings: () -> Unit, dismiss: () -> Unit) {
    AlertDialog(onDismissRequest = dismiss, modifier = Modifier.testTag("accessibility_recovery_dialog"),
        title = { Text(health.title) }, text = { Text(health.instructions) },
        confirmButton = { TextButton(settings) { Text(health.action) } },
        dismissButton = { TextButton(dismiss) { Text("Ahora no") } })
}
