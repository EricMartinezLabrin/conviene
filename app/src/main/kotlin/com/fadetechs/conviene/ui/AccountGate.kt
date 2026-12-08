package com.fadetechs.conviene.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clerk.ui.auth.AuthView
import com.clerk.api.Clerk
import com.fadetechs.conviene.BuildConfig
import com.fadetechs.conviene.auth.AccountSession
import com.fadetechs.conviene.core.Country
import com.fadetechs.conviene.data.OwnerScope
import com.fadetechs.conviene.data.accountOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable internal fun AccountGate(session: AccountSession, content: @Composable () -> Unit) {
    val account by session.account.collectAsStateWithLifecycle()
    val confirmedCountry by session.prefs.accountCountry.collectAsStateWithLifecycle(initialValue = null)
    val pending by session.pendingAccount.collectAsStateWithLifecycle()
    val error by session.error.collectAsStateWithLifecycle()
    val clerkReady by Clerk.isInitialized.collectAsStateWithLifecycle()
    val initializationError by Clerk.initializationError.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var binding by remember(pending) { mutableStateOf(false) }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground
    ) {
        when {
            pending != null -> LocalDataChoice(binding) { importPrevious ->
                if (!binding) {
                    binding = true
                    scope.launch {
                        try {
                            session.finishBinding(importPrevious)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            session.error.value = e.message ?: "No se pudo vincular la cuenta. Intenta de nuevo."
                        } finally {
                            binding = false
                        }
                    }
                }
            }
            account != null -> key(account) {
                content()
                if(confirmedCountry == null) {
                    var country by remember { mutableStateOf(Country.MX) }
                    AlertDialog(
                        onDismissRequest = {},
                        title = { Text("Confirma tu país") },
                        text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Usaremos tu país para que el equipo comercial correspondiente pueda atender tu cuenta. No consultamos tu ubicación GPS.")
                            Country.entries.forEach { option ->
                                OutlinedButton(onClick = { country=option }, modifier=Modifier.fillMaxWidth()) {
                                    Text("${if(country==option) "✓ " else ""}${if(option==Country.MX) "México" else "Chile"}")
                                }
                            }
                        } },
                        confirmButton = { TextButton(onClick = {
                            val owner=account?.let(::accountOwner) ?: return@TextButton
                            scope.launch {
                                try { withContext(OwnerScope(owner)) { session.prefs.confirmAccountCountry(country) } }
                                catch(e:CancellationException) { throw e }
                                catch(_:Exception) { session.error.value="No se pudo guardar tu país. Vuelve a intentar." }
                            }
                        }) { Text("Confirmar país") } }
                    )
                }
            }
            BuildConfig.CLERK_PUBLISHABLE_KEY.isBlank() -> Column(
                Modifier.safeDrawingPadding().padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text("Conviene", style = MaterialTheme.typography.headlineLarge)
                Text("Esta instalación necesita configurar el acceso a cuentas antes del primer inicio de sesión. Tus datos anteriores se conservan.")
            }
            else -> AccountSignInGate(clerkReady, initializationError != null, { Clerk.reinitialize() }) {
                AuthView(Modifier.fillMaxSize())
            }
        }
        error?.let {
            AlertDialog(
                onDismissRequest = { session.error.value = null },
                title = { Text("Cuenta") },
                text = { Text(it) },
                confirmButton = { TextButton({ session.error.value = null }) { Text("Entendido") } }
            )
        }
    }
}

/** AuthView reads the loaded instance settings; never compose it before Clerk is ready. */
@Composable internal fun AccountSignInGate(ready: Boolean, failed: Boolean, onRetry: () -> Unit,
    authContent: @Composable () -> Unit) {
    if (ready) {
        authContent()
    } else {
        Box(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp), contentAlignment = Alignment.Center) {
            Column(Modifier.widthIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Text("Conviene", style = MaterialTheme.typography.headlineLarge)
                if (failed) {
                    Text("No se pudo preparar el inicio de sesión. Comprueba tu conexión y vuelve a intentar.")
                    OutlinedButton(onClick = onRetry) { Text("Reintentar acceso") }
                } else {
                    CircularProgressIndicator(color = AppColors.green)
                    Text("Preparando el inicio de sesión…")
                }
            }
        }
    }
}

@Composable internal fun LocalDataChoice(busy: Boolean, onContinue: (Boolean) -> Unit) {
    Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 520.dp).fillMaxWidth()
                .verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            Text("CONVIENE / TU CUENTA", color = AppColors.green, style = MaterialTheme.typography.labelLarge)
            Surface(shape = RoundedCornerShape(16.dp), color = AppColors.panel) {
                Icon(
                    Icons.Default.PhoneAndroid, contentDescription = null,
                    modifier = Modifier.padding(16.dp).size(32.dp), tint = AppColors.green
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Tus datos en este teléfono", style = MaterialTheme.typography.headlineLarge)
                Text(
                    "Elige cómo quieres empezar con tu cuenta.",
                    style = MaterialTheme.typography.bodyLarge, color = AppColors.muted
                )
            }
            Card(
                colors = CardDefaults.cardColors(containerColor = AppColors.panel, contentColor = AppColors.cream),
                shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, AppColors.line)
            ) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("Conserva tu historial", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Puedes vincular los viajes, gastos y ajustes anteriores que aún no pertenecen a una cuenta.",
                        style = MaterialTheme.typography.bodyLarge
                    )
                    HorizontalDivider(color = AppColors.line)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Default.Lock, contentDescription = null, tint = AppColors.green, modifier = Modifier.size(20.dp))
                        Text(
                            "Estos datos se quedan en este teléfono. Vincularlos no los envía al servidor ni permite que otras cuentas los vean.",
                            style = MaterialTheme.typography.bodyMedium, color = AppColors.muted
                        )
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ActionButton({ onContinue(true) }, Modifier.fillMaxWidth(), enabled = !busy) {
                    Text("Vincular datos anteriores", textAlign = TextAlign.Center)
                }
                OutlinedButton(
                    { onContinue(false) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    enabled = !busy, border = BorderStroke(1.dp, AppColors.line),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)
                ) { Text("Empezar sin importar", textAlign = TextAlign.Center) }
                Text(
                    "Si empiezas sin importar, tu cuenta comenzará con un historial vacío. Los datos anteriores no se borran.",
                    style = MaterialTheme.typography.bodySmall, color = AppColors.muted
                )
                if (busy) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator(Modifier.size(20.dp), color = AppColors.green, strokeWidth = 2.dp)
                        Text("Preparando tu cuenta…", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}
