package com.fadetechs.conviene.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.*
import com.fadetechs.conviene.core.*
import com.fadetechs.conviene.data.*
import com.fadetechs.conviene.service.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable internal fun FirstRunSetup(vm: AppViewModel, config: DriverConfig, progress: InitialSetupProgress,
    overlay: () -> Unit, accessibility: () -> Unit, notifications: () -> Unit) {
    val country by vm.prefs.accountCountry.collectAsStateWithLifecycle(initialValue=null)
    fun move(stage: InitialSetupStage) {
        vm.action(false) {
            withContext(OwnerScope(progress.owner)) {
                vm.prefs.saveInitialSetupStage(stage)
            }
        }
    }
    val stage=progress.stage
    if(stage==InitialSetupStage.PERMISSIONS) BackHandler {move(InitialSetupStage.SIGNALS)}
    Surface(Modifier.fillMaxSize(),color=AppColors.canvas,contentColor=AppColors.cream) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().testTag("first_run_setup")) {
            Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Text("Primeros pasos · ${if(stage==InitialSetupStage.SIGNALS) 1 else 2} de 2",modifier=Modifier.testTag("setup_stage"),style=MaterialTheme.typography.labelLarge)
                LinearProgressIndicator(progress={ if(stage==InitialSetupStage.SIGNALS) .5f else 1f },modifier=Modifier.fillMaxWidth(),color=AppColors.green,trackColor=AppColors.surface)
            }
            if(stage==InitialSetupStage.SIGNALS) {
                val selectedCountry=country ?: config.country
                val seed=if(config.configured) config else config.copy(country=selectedCountry,
                    enabled=if(selectedCountry==Country.CL) config.enabled-Platform.DIDI else config.enabled)
                Box(Modifier.weight(1f)) {
                    RulesEditor(vm,seed,{},{},stage,progress.owner)
                }
            } else Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
                SetupPermissions(vm,overlay,accessibility,notifications,
                    back={move(InitialSetupStage.SIGNALS)},next={move(InitialSetupStage.COMPLETE)})
                PrivacyPolicyLink(vm)
            }
        }
    }
}

@Composable private fun SetupPermissions(vm: AppViewModel, overlay: () -> Unit, accessibility: () -> Unit,
    notifications: () -> Unit, back: () -> Unit, next: () -> Unit) {
    val context=LocalContext.current
    val lifecycle=LocalActivity.current as? LifecycleOwner ?: LocalLifecycleOwner.current
    val consent by vm.screenReadingConsent.collectAsStateWithLifecycle(lifecycleOwner=lifecycle)
    val connected by vm.radar.accessibilityConnected.collectAsStateWithLifecycle(lifecycleOwner=lifecycle)
    var checkedAt by remember {mutableLongStateOf(SystemClock.elapsedRealtime())}
    var now by remember {mutableLongStateOf(SystemClock.elapsedRealtime())}
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME,lifecycleOwner=lifecycle){checkedAt=SystemClock.elapsedRealtime();now=checkedAt}
    LaunchedEffect(Unit){while(true){delay(1000);now=SystemClock.elapsedRealtime()}}
    val health=accessibilityHealth(accessibilityEnabled(context),connected,now,checkedAt)
    val overlayAllowed=Settings.canDrawOverlays(context)
    val readingAllowed=consent&&health==AccessibilityHealth.READY
    val noticesAllowed=Build.VERSION.SDK_INT<33 || ContextCompat.checkSelfPermission(context,Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED
    val batteryOptimized=batteryOptimizationEnabled(context)
    PageTitle("Prepara el radar","PERMISOS Y CONTROL",AppColors.blue)
    Text("El radar necesita mostrar tarjetas sobre otras apps y leer las ofertas por accesibilidad. Android te pedirá confirmarlo; revisa el aviso antes de decidir.")
    OutlinedButton(overlay,Modifier.fillMaxWidth().testTag("setup_overlay")){Text(if(overlayAllowed)"✓ Tarjeta flotante permitida" else "Permitir tarjeta flotante")}
    OutlinedButton(accessibility,Modifier.fillMaxWidth().testTag("setup_accessibility")){Text(if(readingAllowed)"✓ Accesibilidad conectada" else "Revisar accesibilidad")}
    if(health==AccessibilityHealth.DISABLED || health==AccessibilityHealth.RESTART_REQUIRED) AccessibilityAdvice(health,accessibility)
    if(!consent) Text("Falta aceptar el aviso de lectura de pantalla.",color=AppColors.muted)
    if(Build.VERSION.SDK_INT>=33 && !readingAllowed) Text("Si Android bloquea la activación por una instalación externa, revisa Permitir ajustes restringidos en la información de Conviene y vuelve a Accesibilidad.",style=MaterialTheme.typography.bodySmall,color=AppColors.muted)
    if(!noticesAllowed) OutlinedButton(notifications,Modifier.fillMaxWidth().testTag("setup_notifications")){Text("Permitir avisos (opcional)")}
    else Text("✓ Notificaciones permitidas",color=AppColors.green)
    if(batteryOptimized) BatteryOptimizationAdvice(true) {
        if(!openBatteryOptimizationSettings(context)) vm.error.value="Abre Ajustes de Android → Aplicaciones → Conviene → Batería para revisar la optimización."
    }
    Text("Puedes revisar los permisos después y continuar usando Finanzas. El radar permanecerá bloqueado mientras falten los permisos necesarios.",style=MaterialTheme.typography.bodySmall,color=AppColors.muted)
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        OutlinedButton(back,Modifier.weight(1f).testTag("setup_back")){Text("Atrás")}
        OutlinedButton(next,Modifier.weight(1f).testTag("setup_permissions_next")){Text(if(overlayAllowed&&readingAllowed)"Continuar" else "Continuar sin radar")}
    }
}
