package com.fadetechs.conviene.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.fadetechs.conviene.core.AppRelease

@Composable internal fun AppUpdateDialog(release: AppRelease, onDismiss: () -> Unit, onDownload: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Actualización disponible") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Conviene ${release.versionName} está disponible.")
            if (release.notes.isNotBlank()) Text(release.notes)
            Text("Se abrirá la descarga oficial. Android te pedirá confirmar la instalación.")
        } },
        confirmButton = { OutlinedButton(onClick = onDownload) { Text("Descargar actualización") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Más tarde") } })
}
