package com.fadetechs.conviene.ui

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.activity.compose.LocalActivity
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fadetechs.conviene.BuildConfig
import com.fadetechs.conviene.core.*
import com.fadetechs.conviene.data.Ledger
import com.fadetechs.conviene.service.accessibilityEnabled
import com.fadetechs.conviene.service.accessibilityHealth
import com.fadetechs.conviene.service.AccessibilityHealth
import com.fadetechs.conviene.service.label
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import java.math.BigDecimal
import java.math.MathContext
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

internal fun displayAmount(value: BigDecimal?, country: Country) = value?.money(country)?.let { "\$$it" } ?: "—"
internal fun localDay(at: Long): java.time.LocalDate = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate()

@Composable internal fun ContentCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier.fillMaxWidth(), shape=RoundedCornerShape(24.dp), border=BorderStroke(1.dp,AppColors.line),
        colors=CardDefaults.cardColors(containerColor=AppColors.panel,contentColor=AppColors.cream)) {
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp),content=content)
    }
}
@Composable internal fun StatePill(label: String, color: Color, modifier: Modifier = Modifier) {
    Surface(modifier,shape=RoundedCornerShape(12.dp),color=color.copy(alpha=.10f),contentColor=color) {
        Text(label,Modifier.padding(horizontal=8.dp,vertical=6.dp),style=MaterialTheme.typography.labelSmall)
    }
}
@Composable internal fun ConvieneTopBar(config: DriverConfig, city: String, entitlement: Entitlement, migration: () -> Unit, premium: () -> Unit,
    unread: Int = 0, notifications: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().background(AppColors.canvas).statusBarsPadding().padding(horizontal=16.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                Text("Conviene",style=MaterialTheme.typography.titleSmall)
                Surface(shape=RoundedCornerShape(6.dp),color=AppColors.surface,border=BorderStroke(1.dp,AppColors.line)) {
                    Text(config.country.currency,Modifier.padding(horizontal=5.dp,vertical=2.dp),color=AppColors.muted,style=MaterialTheme.typography.labelSmall)
                }
            }
            Text("$city · Análisis local",style=MaterialTheme.typography.labelSmall,color=AppColors.muted,maxLines=1,overflow=TextOverflow.Ellipsis)
        }
        IconButton(notifications,Modifier.testTag("notification_bell")) {
            BadgedBox(badge={if(unread>0) Badge(containerColor=AppColors.green,contentColor=AppColors.canvas){Text(unread.toString())}}) {
                Icon(Icons.Default.Notifications,if(unread>0) "Notificaciones, $unread sin leer" else "Notificaciones",tint=AppColors.cream)
            }
        }
        IconButton(migration,Modifier.testTag("migration_entry")) {Icon(Icons.Default.FileDownload,"Datos locales",tint=AppColors.muted)}
        Surface(onClick=premium,modifier=Modifier.heightIn(min=48.dp).testTag("nav_premium"),shape=RoundedCornerShape(12.dp),color=AppColors.orange.copy(alpha=.12f),contentColor=AppColors.orange) {
            Row(Modifier.padding(horizontal=10.dp,vertical=12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                Icon(Icons.Default.WorkspacePremium,null,Modifier.size(16.dp))
                Text(when{entitlement.status=="DEVELOPMENT"->"Pro Dev";entitlement.permitsAnalysis(System.currentTimeMillis())->"Pro";else->"Premium"},style=MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable internal fun MigrationDetails(vm: AppViewModel, close: () -> Unit) {
    val pending by vm.accountSession.pendingAccount.collectAsStateWithLifecycle()
    val scope=rememberCoroutineScope()
    var busy by remember {mutableStateOf(false)}
    if(pending!=null) LocalDataChoice(busy) {import->
        busy=true
        scope.launch {try{vm.accountSession.finishBinding(import);close()}catch(e:CancellationException){throw e}catch(e:Exception){vm.error.value=e.message}finally{busy=false}}
    } else Column(Modifier.fillMaxWidth().padding(24.dp).navigationBarsPadding(),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        Text("Datos locales",style=MaterialTheme.typography.titleLarge)
        StatePill("Cuenta vinculada",AppColors.green)
        Text("La importación se ofrece al iniciar sesión si hay una cuenta pendiente de vincular.",color=AppColors.muted)
        Text("Viajes y gastos permanecen en este teléfono.",style=MaterialTheme.typography.bodySmall,color=AppColors.muted)
        ActionButton(close,Modifier.fillMaxWidth()){Text("Entendido")}
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun RadarScreen(vm: AppViewModel, config: DriverConfig, ledger: Ledger, entitlement: Entitlement, settings: () -> Unit, edit: (Editor) -> Unit,
    overlay: () -> Unit, accessibility: () -> Unit, notifications: () -> Unit, capture: () -> Unit, premium: () -> Unit) {
    // The radar belongs to the foreground service, not to a navigation transition.
    // A visible destination can retain an inactive back-stack lifecycle after navigation.
    val radarLifecycle = LocalActivity.current as? LifecycleOwner ?: LocalLifecycleOwner.current
    val active by vm.radar.active.collectAsStateWithLifecycle(lifecycleOwner=radarLifecycle)
    val starting by vm.radar.starting.collectAsStateWithLifecycle(lifecycleOwner=radarLifecycle)
    val checkingAccess by vm.checkingAccess.collectAsStateWithLifecycle(lifecycleOwner=radarLifecycle)
    val message by vm.radar.message.collectAsStateWithLifecycle(lifecycleOwner=radarLifecycle)
    val evaluations by vm.radar.evaluations.collectAsStateWithLifecycle(lifecycleOwner=radarLifecycle)
    val capturing by vm.radar.capturing.collectAsStateWithLifecycle(lifecycleOwner=radarLifecycle)
    val nativeCapture by vm.radar.nativeCaptureAvailable.collectAsStateWithLifecycle(lifecycleOwner=radarLifecycle)
    val ocrStatus by vm.radar.ocrStatus.collectAsStateWithLifecycle(lifecycleOwner=radarLifecycle)
    val consent by vm.screenReadingConsent.collectAsStateWithLifecycle(lifecycleOwner=radarLifecycle)
    val accessibilityConnected by vm.radar.accessibilityConnected.collectAsStateWithLifecycle(lifecycleOwner=radarLifecycle)
    val offerSounds by vm.prefs.offerSounds.collectAsStateWithLifecycle(initialValue=true,lifecycleOwner=radarLifecycle)
    val offerCarAlerts by vm.prefs.offerCarAlerts.collectAsStateWithLifecycle(initialValue=false,lifecycleOwner=radarLifecycle)
    val context=LocalContext.current
    var permissionSheet by rememberSaveable {mutableStateOf(false)}
    var contributionSheet by rememberSaveable {mutableStateOf(false)}
    val contribution by vm.prefs.marketConsent.collectAsStateWithLifecycle(initialValue=ContributionConsent(false,null),lifecycleOwner=radarLifecycle)
    var permissionRevision by remember {mutableIntStateOf(0)}
    var accessibilityCheckedAt by remember {mutableLongStateOf(android.os.SystemClock.elapsedRealtime())}
    var accessibilityNow by remember {mutableLongStateOf(android.os.SystemClock.elapsedRealtime())}
    var accessibilityPrompt by rememberSaveable {mutableStateOf(false)}
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME,lifecycleOwner=radarLifecycle){
        permissionRevision++
        accessibilityCheckedAt=android.os.SystemClock.elapsedRealtime()
        accessibilityNow=accessibilityCheckedAt
    }
    var now by remember {mutableLongStateOf(System.currentTimeMillis())}
    LaunchedEffect(Unit){while(true){delay(1000);now=System.currentTimeMillis();accessibilityNow=android.os.SystemClock.elapsedRealtime()}}
    val overlayAllowed=remember(permissionRevision,permissionSheet){Settings.canDrawOverlays(context)}
    val batteryOptimized=remember(permissionRevision,permissionSheet){batteryOptimizationEnabled(context)}
    val batterySettings: () -> Unit = {
        if(!openBatteryOptimizationSettings(context)) vm.error.value = "No se pudieron abrir los ajustes. Abre Ajustes de Android → Aplicaciones → Conviene → Batería y revisa la optimización."
    }
    val readingHealth=accessibilityHealth(accessibilityEnabled(context),accessibilityConnected,accessibilityNow,accessibilityCheckedAt)
    val readingAllowed=consent&&readingHealth==AccessibilityHealth.READY
    LaunchedEffect(readingHealth,consent){if(readingAllowed)accessibilityPrompt=false}
    val noticesAllowed=android.os.Build.VERSION.SDK_INT<33 || ContextCompat.checkSelfPermission(context,Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED
    val today=localDay(now)
    val trips=ledger.trips.filter {it.evaluation.offer.country==config.country&&localDay(it.finishedAt?:it.evaluation.offer.timestamp)==today}
    val expenses=ledger.expenses.filter {it.country==config.country&&localDay(it.timestamp)==today}
    val extras=ledger.extras.filter {it.country==config.country&&localDay(it.timestamp)==today}
    val report=Finance.summarize(trips,expenses,extras)
    val estimatedNet=report.estimatedNet
    val shift=ledger.shifts.firstOrNull {it.endedAt==null}
    val evaluated=ledger.offers.count {it.offer.country==config.country&&localDay(it.offer.timestamp)==today}
    val pricedTrips=trips.filter {it.incomeConfirmed}
    val energy=if(pricedTrips.any {it.evaluation.energyCost==null}) null else pricedTrips.fold(BigDecimal.ZERO){sum,t->sum+t.evaluation.energyCost!!}
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        TrialOfferBanner(vm)
        ContentCard {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        val pulse=if(active){val transition=rememberInfiniteTransition(label="Radar");val alpha by transition.animateFloat(.35f,1f,infiniteRepeatable(tween(1200),RepeatMode.Reverse),label="Estado");alpha}else 1f
                        Box(Modifier.size(8.dp).alpha(pulse).background(if(active)AppColors.green else AppColors.muted,RoundedCornerShape(50)))
                        Text(if(checkingAccess) "Verificando acceso…" else if(starting) "Iniciando radar…" else if(active)"Radar escuchando" else "Radar en pausa",style=MaterialTheme.typography.titleMedium)
                    }
                    Text(when {starting->"Comprobando permisos y acceso";active->"Analizando ofertas visibles";message!="Detector detenido"->message;!entitlement.permitsAnalysis(System.currentTimeMillis())->"Acceso pendiente · abre Premium";else->"Listo para tu próxima oferta"},style=MaterialTheme.typography.bodySmall,color=AppColors.muted)
                }
                FilledIconButton({
                    when {
                        active -> vm.stopRadar()
                        else -> vm.prepareRadarStart(ready={if(!readingAllowed) accessibilityPrompt=true else vm.startRadar()},purchase=premium)
                    }
                },enabled=config.configured && !starting && !checkingAccess,modifier=Modifier.size(64.dp).testTag("radar_control"),shape=RoundedCornerShape(16.dp),colors=IconButtonDefaults.filledIconButtonColors(containerColor=if(active)AppColors.red else AppColors.green,contentColor=AppColors.canvas)) {
                    if(starting || checkingAccess) CircularProgressIndicator(Modifier.size(28.dp),strokeWidth=2.dp)
                    else Icon(if(active)Icons.Default.Stop else Icons.Default.PlayArrow,if(active)"Detener radar" else "Iniciar radar",Modifier.size(34.dp))
                }
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                StatePill("${if(overlayAllowed)"✓" else "!"} Overlay",if(overlayAllowed)AppColors.green else AppColors.orange)
                StatePill("${if(readingAllowed)"✓" else "!"} Lectura",if(readingAllowed)AppColors.green else AppColors.orange)
                StatePill("${if(noticesAllowed)"✓" else "!"} Avisos",if(noticesAllowed)AppColors.green else AppColors.orange)
                TextButton({permissionSheet=true},Modifier.testTag("permissions_entry")){Text("Permisos")}
            }
            if(!noticesAllowed) Text("Permite las notificaciones para recibir un aviso si el radar se detiene.",style=MaterialTheme.typography.bodySmall,color=AppColors.orange)
            if(readingHealth==AccessibilityHealth.DISABLED || readingHealth==AccessibilityHealth.RESTART_REQUIRED)
                AccessibilityAdvice(readingHealth,accessibility)
            if(batteryOptimized) BatteryOptimizationAdvice(true,batterySettings)
            ActionButton({vm.startRadar(true)},Modifier.fillMaxWidth(),config.configured && !starting){Text("Probar tarjeta flotante (Simular oferta)")}
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text("Sonidos del semáforo",style=MaterialTheme.typography.titleSmall)
                    Text("Verde: positivo · Amarillo: neutro · Rojo: negativo",style=MaterialTheme.typography.bodySmall,color=AppColors.muted)
                }
                Switch(checked=offerSounds,onCheckedChange={enabled->vm.action(false) {vm.prefs.saveOfferSounds(enabled)}},modifier=Modifier.semantics {contentDescription="Sonidos del semáforo"})
            }
            if(!config.configured) TextButton(settings){Text("Configurar vehículo y metas")}
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text("Avisos de ofertas",style=MaterialTheme.typography.titleSmall)
                    Text(if(BuildConfig.DEBUG) "Recibe avisos silenciosos en la barra de notificaciones del teléfono. En pruebas puedes solicitar un toque en Aceptar de DiDi desde el aviso. Nunca acepta por sí solo."
                        else "Recibe avisos con la rentabilidad de las ofertas en la barra de notificaciones del teléfono, sin sonido ni ventana emergente. Requiere permitir las notificaciones de Conviene.",style=MaterialTheme.typography.bodySmall,color=AppColors.muted)
                }
                Switch(checked=offerCarAlerts,onCheckedChange={enabled->vm.action(false) {vm.prefs.saveOfferCarAlerts(enabled)}},modifier=Modifier.semantics {contentDescription="Avisos de ofertas"})
            }
            if(active && message.isNotBlank()&&message!="Detector detenido") Text(message,style=MaterialTheme.typography.bodySmall,color=AppColors.muted,maxLines=3,overflow=TextOverflow.Ellipsis)
        }
        ContentCard {
            Text(if(config.dailyGoal.signum()>0) "Meta diaria" else "Tu día",style=MaterialTheme.typography.titleSmall)
            Text("Utilidad libre hoy · estimada",style=MaterialTheme.typography.bodySmall,color=AppColors.muted)
            Row(verticalAlignment=Alignment.Bottom,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Text(displayAmount(report.estimatedNet,config.country),color=AppColors.green,style=MaterialTheme.typography.displaySmall)
                if(config.dailyGoal.signum()>0) Text("/ ${displayAmount(config.dailyGoal,config.country)}",Modifier.padding(bottom=4.dp),color=AppColors.muted,style=MaterialTheme.typography.bodySmall)
            }
            if(config.dailyGoal.signum()>0 && estimatedNet!=null) LinearProgressIndicator(progress={estimatedNet.divide(config.dailyGoal,MathContext.DECIMAL64).toFloat().coerceIn(0f,1f)},modifier=Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(12.dp)),color=AppColors.green,trackColor=AppColors.surface)
            if(report.estimatedNet==null || config.efficiency==0.0 || config.energyPrice.signum()==0) Text("Agrega tus costos en Reglas si quieres estimar tu utilidad. El semáforo funciona con el pago ofrecido.",style=MaterialTheme.typography.bodySmall,color=AppColors.muted)
            if(config.dailyGoal.signum()==0) TextButton(settings){Text("Agregar meta diaria (opcional)")}
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                SmallMetric("Promedio /km",displayAmount(report.perKm,config.country),Modifier.weight(1f))
                SmallMetric("Evaluados",evaluated.toString(),Modifier.weight(1f))
                SmallMetric(if(config.energy==Energy.ELECTRIC)"Energía est." else "Gasolina est.",displayAmount(energy,config.country),Modifier.weight(1f),AppColors.orange)
            }
        }
        ContentCard {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                    Text("Jornada",style=MaterialTheme.typography.titleMedium)
                    StatePill(if(shift==null)"Sin iniciar" else "Activa · ${(now-shift.startedAt)/60000} min",if(shift==null)AppColors.muted else AppColors.green)
                }
                TextButton({vm.toggleShift()},Modifier.testTag("shift_control")){Text(if(shift==null)"Iniciar turno" else "Finalizar turno")}
            }
            val measured=ledger.trips.filter {it.shiftId==shift?.id && shift!=null}.sumOf {t->val end=t.finishedAt?:now.takeIf {t.status==TripStatus.ACTIVE};val start=t.startedAt;if(start!=null&&end!=null&&end>start)end-start else 0L}
            if(shift!=null)Text("${measured/60000} min registrados en viajes",style=MaterialTheme.typography.bodySmall,color=AppColors.muted)
            Text(if(shift!=null && !active && !starting) "Activa el radar y concede los permisos para detectar los viajes aceptados."
                else "Al iniciar el turno se activa el radar. Las aceptaciones detectadas se guardan en Finanzas como pendientes; confirma el ingreso final al terminar cada viaje.",style=MaterialTheme.typography.bodySmall,color=AppColors.muted)
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                ActionButton({edit(Editor("trip"))},Modifier.weight(1f),config.configured){Text("+ Registrar viaje")}
                ActionButton({edit(Editor("expense"))},Modifier.weight(1f),config.configured){Text("+ Registrar gasto")}
            }
            TextButton({edit(Editor("extra"))},enabled=config.configured){Text("+ Propina o bono adicional")}
        }
        evaluations.forEach {EvaluationPanel(it.evaluation)}
        Text("Últimas ofertas",style=MaterialTheme.typography.titleMedium)
        if(ledger.offers.none {it.offer.country==config.country})Text("Sin ofertas guardadas",color=AppColors.muted)
        ledger.offers.filter {it.offer.country==config.country}.take(10).forEach {value->ContentCard {
            Text(value.offer.platform.label,style=MaterialTheme.typography.titleSmall)
            StatePill(value.level.label(),when(value.level){Level.HIGH->AppColors.green;Level.MEDIUM->AppColors.orange;Level.LOW->AppColors.red;else->AppColors.muted})
            Text("${displayAmount(value.offeredPerKm,config.country)}/km",style=MaterialTheme.typography.titleMedium)
            if(!value.ratedOnOfferedPayment)Text("Histórico sobre utilidad neta",style=MaterialTheme.typography.bodySmall,color=AppColors.muted)
            TextButton({vm.action{vm.repository.pending(value)}}){Text("Guardar viaje pendiente")}
        }}
    }
    if(permissionSheet) ModalBottomSheet(onDismissRequest={permissionSheet=false},sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),containerColor=AppColors.panel) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp).navigationBarsPadding(),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text("Permisos y privacidad",style=MaterialTheme.typography.titleLarge)
            StatePill("Procesamiento local",AppColors.blue)
            Text("Imágenes no guardadas ni enviadas.",style=MaterialTheme.typography.bodySmall,color=AppColors.muted)
            ActionButton(overlay,Modifier.fillMaxWidth()){Text("Overlay: ${if(overlayAllowed)"concedido" else "pendiente"}")}
            ActionButton(accessibility,Modifier.fillMaxWidth()){Text("Accesibilidad: ${when(readingHealth){AccessibilityHealth.DISABLED->"desactivada";AccessibilityHealth.CONNECTING->"conectando";AccessibilityHealth.READY->"conectada";AccessibilityHealth.RESTART_REQUIRED->"reiniciar servicio"}}")}
            if(readingHealth==AccessibilityHealth.DISABLED || readingHealth==AccessibilityHealth.RESTART_REQUIRED)
                AccessibilityAdvice(readingHealth,accessibility)
            ActionButton(notifications,Modifier.fillMaxWidth()){Text("Permitir notificaciones")}
            BatteryOptimizationAdvice(batteryOptimized,batterySettings)
            Text("Algunos fabricantes también tienen ajustes de inicio automático o suspensión de apps. Si la accesibilidad se desactiva, revisa esos ajustes y vuelve a habilitarla en Accesibilidad.",style=MaterialTheme.typography.bodySmall,color=AppColors.muted)
            ActionButton(capture,Modifier.fillMaxWidth(),active&&!capturing){Text(if(capturing)"OCR activo" else "Autorizar sesión OCR")}
            Text("Lectura: $ocrStatus",style=MaterialTheme.typography.bodySmall,color=AppColors.muted)
            Text(if(nativeCapture)"Captura por accesibilidad habilitada" else "Alternativa: sesión OCR manual",style=MaterialTheme.typography.bodySmall,color=AppColors.muted)
            if(consent)OutlinedButton({vm.revokeScreenReadingConsent()},Modifier.fillMaxWidth().testTag("revoke_screen_reading")){Text("Retirar consentimiento de lectura")}
            else StatePill("Aviso de lectura pendiente",AppColors.orange)
            HorizontalDivider(color=AppColors.line)
            Text("Compartir estadísticas · opcional",style=MaterialTheme.typography.titleMedium)
            Text("Ayuda a elaborar referencias del mercado por ciudad. El radar y tus finanzas funcionan aunque no compartas datos.",style=MaterialTheme.typography.bodySmall,color=AppColors.muted)
            ActionButton({permissionSheet=false;contributionSheet=true},Modifier.fillMaxWidth().testTag("contribution_permissions")) {
                Text(if(contribution.enabled) "Administrar datos compartidos" else "Revisar datos y decidir")
            }
            Text(if(contribution.enabled) "Estadísticas compartidas: activadas" else "Estadísticas compartidas: desactivadas",style=MaterialTheme.typography.bodySmall,color=AppColors.muted)
            PrivacyPolicyLink(vm)
        }
    }
    if(accessibilityPrompt) AccessibilityRecoveryDialog(readingHealth,
        settings={accessibilityPrompt=false;accessibility()},dismiss={accessibilityPrompt=false})
    if(contributionSheet) ModalBottomSheet(onDismissRequest={contributionSheet=false},sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),containerColor=AppColors.panel) {
        Box(Modifier.fillMaxHeight(.9f)) {
            AccountSettings(vm,statisticsOnly=true,onBack={contributionSheet=false;permissionSheet=true})
        }
    }
}

@Composable private fun SmallMetric(label: String, value: String, modifier: Modifier, color: Color = AppColors.cream) {
    Surface(modifier,shape=RoundedCornerShape(12.dp),color=AppColors.surface) {
        Column(Modifier.padding(10.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
            Text(label,style=MaterialTheme.typography.labelSmall,color=AppColors.muted)
            Text(value,style=MaterialTheme.typography.titleSmall,color=color)
        }
    }
}

@Composable internal fun FinanceOverview(config: DriverConfig, ledger: Ledger, report: FinancialSummary, end: LocalDate) {
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        ContentCard(Modifier.weight(1f)) {
            Text("Utilidad estimada",style=MaterialTheme.typography.labelMedium,color=AppColors.muted)
            Text(displayAmount(report.estimatedNet,config.country),style=MaterialTheme.typography.headlineSmall,color=AppColors.green)
            Text("Cobrado ${displayAmount(report.income,config.country)}",style=MaterialTheme.typography.bodySmall)
            Text("Costo est. ${displayAmount(report.estimatedCosts,config.country)}",style=MaterialTheme.typography.bodySmall,color=AppColors.orange)
        }
        ContentCard(Modifier.weight(1f)) {
            Text("Caja real",style=MaterialTheme.typography.labelMedium,color=AppColors.muted)
            Text(displayAmount(report.cashNet,config.country),style=MaterialTheme.typography.headlineSmall,color=AppColors.blue)
            Text("Cobrado ${displayAmount(report.income,config.country)}",style=MaterialTheme.typography.bodySmall)
            Text("Gastos reg. ${displayAmount(report.expenses,config.country)}",style=MaterialTheme.typography.bodySmall,color=AppColors.orange)
        }
    }
    StatePill("${report.completedTrips} viajes · ${"%.1f".format(report.totalKm)} km  |  ${displayAmount(report.perKm,config.country)}/km · ${displayAmount(report.perHour,config.country)}/h",AppColors.muted)
    if(report.pendingIncomeTrips > 0) Text("Importes parciales: ${report.pendingIncomeTrips} viaje(s) terminado(s) con ingreso por confirmar. Se excluyen de los importes y costos mostrados.",style=MaterialTheme.typography.bodySmall,color=AppColors.orange)
    if(!report.completeDurations)StatePill("Duración incompleta · $/h no disponible",AppColors.orange)
    if(report.estimatedCosts==null) Text("Costos y utilidad pendientes: faltan datos de costos en los viajes registrados. La caja real sigue mostrando tus ingresos y gastos confirmados.",style=MaterialTheme.typography.bodySmall,color=AppColors.muted)
    ContentCard {
        Text("Últimos 7 días",style=MaterialTheme.typography.titleSmall)
        val days=(6L downTo 0L).map {end.minusDays(it)}
        val reports=days.map {day->Finance.summarize(ledger.trips.filter {it.evaluation.offer.country==config.country&&localDay(it.finishedAt?:it.evaluation.offer.timestamp)==day},ledger.expenses.filter {it.country==config.country&&localDay(it.timestamp)==day},ledger.extras.filter {it.country==config.country&&localDay(it.timestamp)==day})}
        val description=days.mapIndexed {i,d->"$d: utilidad ${displayAmount(reports[i].estimatedNet,config.country)}, costo ${displayAmount(reports[i].estimatedCosts,config.country)}"}.joinToString("; ")
        Canvas(Modifier.fillMaxWidth().height(120.dp).testTag("finance_chart").semantics {contentDescription=description}) {
            val maxPositive=reports.maxOf {maxOf(it.estimatedNet?.toFloat()?:0f,it.estimatedCosts?.toFloat()?:0f,0f)}
            val maxNegative=reports.maxOf {(-(it.estimatedNet?.toFloat()?:0f)).coerceAtLeast(0f)}
            val span=(maxPositive+maxNegative).coerceAtLeast(1f)
            val plot=size.height-8f
            val zero=plot*(maxPositive/span)
            drawLine(AppColors.line,Offset(0f,zero),Offset(size.width,zero),1.dp.toPx())
            val slot=size.width/7
            reports.forEachIndexed {i,r->
                val value=r.estimatedNet?.toFloat() ?: return@forEachIndexed
                val height=kotlin.math.abs(value)/span*plot
                drawRoundRect(if(value>=0)AppColors.green else AppColors.red,Offset(i*slot+slot*.18f,if(value>=0)zero-height else zero),Size(slot*.28f,height),androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()))
                val costs=(r.estimatedCosts?.toFloat()?:0f)/span*plot
                drawRoundRect(AppColors.orange.copy(alpha=.8f),Offset(i*slot+slot*.52f,zero-costs),Size(slot*.24f,costs),androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()))
            }
        }
        Row(Modifier.fillMaxWidth()){days.forEach {Text(it.format(DateTimeFormatter.ofPattern("EE",Locale("es"))),Modifier.weight(1f),style=MaterialTheme.typography.labelSmall,color=AppColors.muted)}}
        Text("Verde/rojo: utilidad · Ámbar: costo estimado",style=MaterialTheme.typography.labelSmall,color=AppColors.muted)
    }
}

@Composable internal fun MarketAndParking(vm: AppViewModel, config: DriverConfig, activity: Activity, requestLocation: () -> Unit) {
    val results by vm.marketResults.collectAsStateWithLifecycle()
    val message by vm.marketMessage.collectAsStateWithLifecycle()
    val regions by vm.prefs.marketRegions.collectAsStateWithLifecycle(initialValue=initialRegions)
    val consent by vm.prefs.marketConsent.collectAsStateWithLifecycle(initialValue=ContributionConsent(false,null))
    var platform by rememberSaveable(config.country,config.enabled) {mutableStateOf(config.enabled.first())}
    var region by rememberSaveable {mutableStateOf(consent.regionId.orEmpty())}
    var regionTouched by rememberSaveable {mutableStateOf(false)}
    var confirm by remember {mutableStateOf(false)}
    var marketDetail by remember {mutableStateOf(false)}
    LaunchedEffect(Unit){vm.loadRegions()}
    LaunchedEffect(consent.regionId){if(!regionTouched)region=consent.regionId.orEmpty()}
    val selectedRegion=region.takeIf {id->regions.any {it.id==id&&it.country==config.country}}
    LaunchedEffect(platform,selectedRegion,config.country,config.fareBases){vm.loadMarket(platform,selectedRegion,ServiceType.RIDE)}
    fun comparable(metric: MarketMetric)=results[metric]?.takeIf {it.filter.platform==platform&&it.filter.country==config.country&&it.filter.regionId==selectedRegion&&it.filter.serviceType==ServiceType.RIDE&&it.filter.fareBasis==(config.fareBases[platform]?:FareBasis.UNKNOWN)&&it.availability==Availability.AVAILABLE&&it.source!=MarketSource.PROVISIONAL}
    val km=comparable(MarketMetric.OFFER_PER_KM)
    val hourly=comparable(MarketMetric.OFFER_PER_HOUR)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        ContentCard {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text("Referencias por app",Modifier.weight(1f),style=MaterialTheme.typography.titleLarge)
                IconButton({vm.loadMarket(platform,selectedRegion,ServiceType.RIDE)}){Icon(Icons.Default.Refresh,"Actualizar referencias",tint=AppColors.blue)}
            }
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){config.enabled.forEach {p->FilterChip(platform==p,{platform=p},label={Text(p.label)})}}
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                FilterChip(selectedRegion==null,{region="";regionTouched=true},label={Text("Nacional")})
                regions.filter {it.country==config.country}.forEach {r->FilterChip(selectedRegion==r.id,{region=r.id;regionTouched=true},label={Text(r.name)})}
            }
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                SmallMetric("Promedio /km",displayAmount(km?.meanOfRatios,config.country),Modifier.weight(1f),AppColors.blue)
                SmallMetric("Promedio /hora",displayAmount(hourly?.meanOfRatios,config.country),Modifier.weight(1f),AppColors.blue)
            }
            val count=km?.sampleSize?:hourly?.sampleSize
            StatePill(if(count==null)"Sin muestra comparable" else "$count ofertas · Pasajeros",if(count==null)AppColors.orange else AppColors.blue)
            if(message.isNotBlank())Row(verticalAlignment=Alignment.CenterVertically) {
                StatePill(when {message.startsWith("Sin conexión")->"Sin conexión";message.startsWith("Indica")->"Confirma base del pago";else->"Referencias actualizadas"},AppColors.muted,Modifier.weight(1f))
                IconButton({marketDetail=true}){Icon(Icons.Default.Info,"Detalle de referencias",tint=AppColors.muted,modifier=Modifier.size(18.dp))}
            }
            Text("Referencia histórica · No es ganancia de jornada",style=MaterialTheme.typography.labelSmall,color=AppColors.muted)
            ActionButton({confirm=true},Modifier.fillMaxWidth(),km?.meanOfRatios?.signum()==1||hourly?.meanOfRatios?.signum()==1){Text("Usar estos valores en mi Semáforo")}
        }
        ParkingPage(vm,activity,requestLocation)
    }
    if(marketDetail)AlertDialog(onDismissRequest={marketDetail=false},title={Text("Referencias")},text={Text(message)},confirmButton={TextButton({marketDetail=false}){Text("Entendido")}})
    if(confirm)AlertDialog(onDismissRequest={confirm=false},title={Text("¿Aplicar referencias?")},text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text("Mínimos verdes de todas las apps · referencia ${platform.label}")
        Text("/km: ${displayAmount(km?.meanOfRatios?:config.greenKm,config.country)} · /hora: ${displayAmount(hourly?.meanOfRatios?:config.greenHour,config.country)}")
        Text("Los mínimos ámbar se conservan. Se detendrá el radar al guardar.",style=MaterialTheme.typography.bodySmall)
    }},confirmButton={TextButton({val value=config.copy(greenKm=km?.meanOfRatios?:config.greenKm,greenHour=hourly?.meanOfRatios?:config.greenHour);runCatching {value.validate()}.onSuccess {vm.saveConfig(value){confirm=false}}.onFailure {vm.error.value=it.message}}){Text("Aplicar")}},dismissButton={TextButton({confirm=false}){Text("Cancelar")}})
}
