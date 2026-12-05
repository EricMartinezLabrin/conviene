package com.fadetechs.conviene.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fadetechs.conviene.BuildConfig

enum class ScreenReadingPermission { ACCESSIBILITY, SCREEN_CAPTURE }

@Composable
fun ScreenReadingDisclosure(
    permission: ScreenReadingPermission,
    onDecline: () -> Unit,
    onAccept: () -> Unit,
) {
    val accessibility = permission == ScreenReadingPermission.ACCESSIBILITY
    AlertDialog(
        onDismissRequest = onDecline,
        title = { Text(if (accessibility) "Lectura mediante accesibilidad" else "Captura de pantalla para OCR") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (accessibility)
                    "Con el radar activo, Conviene usa el servicio de accesibilidad para leer texto visible y, en Android 11 o superior, tomar capturas cuando Uber, DiDi o inDrive está en primer plano y habilitada en Ajustes. Esto permite calcular la rentabilidad de las ofertas."
                else
                    "Android compartirá la pantalla completa durante esta sesión. Con el radar activo, Conviene analiza capturas cuando una plataforma habilitada en Ajustes está en primer plano para reconocer sus ofertas mediante OCR y calcular su rentabilidad.")
                Text("El contenido leído puede incluir los datos visibles en esas pantallas, como tarifa, distancias, tiempos y datos del pasajero. El texto y las imágenes se procesan en este teléfono; no se guardan las capturas ni se envían imágenes o texto de pantalla al servidor. Se guardan localmente los datos de las ofertas reconocidas y tus registros financieros.")
                Text(if(BuildConfig.DEBUG) "Conviene no acepta ni rechaza viajes automáticamente. Si activas los avisos experimentales de Android Auto, puedes solicitar un toque en Aceptar de DiDi desde una notificación o una respuesta por voz. Solo se intenta tras tu acción explícita y si la misma oferta sigue visible. Puedes detener el radar o revocar accesibilidad en Ajustes de Android."
                    else "Conviene no acepta ni rechaza viajes y no pulsa botones de otras aplicaciones. Puedes detener el radar desde Inicio o la notificación. Puedes revocar accesibilidad en Ajustes de Android o detener la captura desde su aviso del sistema.")
                Text("Aceptar abre la autorización de Android. Puedes rechazar y seguir usando las funciones que no requieren esta lectura.")
            }
        },
        confirmButton = { TextButton(onClick = onAccept) { Text("Aceptar y continuar") } },
        dismissButton = { TextButton(onClick = onDecline) { Text("No aceptar") } },
    )
}
