package com.fadetechs.conviene.ui

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

@Composable internal fun SignOutButton(vm: AppViewModel, modifier: Modifier = Modifier) {
    var confirm by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { confirm = true }, modifier = modifier.testTag("sign_out"), enabled = !busy) {
        Text("Cerrar sesión")
    }
    if(confirm) AlertDialog(
        onDismissRequest = { if(!busy) confirm = false },
        title = { Text("¿Cerrar sesión?") },
        text = { Text("Se detendrán el radar y la sincronización. Tus registros locales se conservarán para esta cuenta.") },
        confirmButton = {
            TextButton(onClick = {
                busy = true
                // AccountGate removes this UI after local sign-out; the ViewModel must finish the operation.
                vm.action(false) { vm.accountSession.signOut(); confirm = false }
                    .invokeOnCompletion { busy = false }
            }, enabled = !busy) { Text(if(busy) "Cerrando sesión…" else "Cerrar sesión") }
        },
        dismissButton = { TextButton(onClick = { confirm = false }, enabled = !busy) { Text("Cancelar") } }
    )
}
