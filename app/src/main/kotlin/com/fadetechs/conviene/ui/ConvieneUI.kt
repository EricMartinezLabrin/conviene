package com.fadetechs.conviene.ui

import android.Manifest
import android.app.Activity
import android.content.*
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.os.*
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.*
import com.fadetechs.conviene.core.*
import com.fadetechs.conviene.BuildConfig
import com.fadetechs.conviene.data.*
import com.fadetechs.conviene.service.*
import java.math.BigDecimal
import java.time.*
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay

private val dateFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
private fun date(at: Long) = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(dateFormat)
private fun day(at: Long) = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate()
private fun money(amount: BigDecimal?, country: Country) = amount?.money(country)?.toPlainString()?.let { "${country.currency} $it" } ?: "—"
private fun Level.color() = when(this) { Level.HIGH -> Color(0xff10b981); Level.MEDIUM -> Color(0xfff59e0b); Level.LOW -> Color(0xffef4444); Level.UNKNOWN -> Color(0xff94a3b8) }
private fun decimalInput(text: String): BigDecimal = text.trim().replace(',', '.').toBigDecimalOrNull() ?: throw IllegalArgumentException("Usa números sin separador de miles; ejemplo: 24.50")

@Composable private fun Page(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(20.dp), content = content)
}
@Composable private fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, AppColors.line),
        colors = CardDefaults.cardColors(containerColor = AppColors.panel), elevation = CardDefaults.cardElevation(0.dp)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}
/** The public URL comes from the build (-PprivacyPolicyUrl); release tasks refuse to build without it. */
@Composable internal fun PrivacyPolicyLink(vm: AppViewModel) {
    val context = LocalContext.current
    val url = BuildConfig.PRIVACY_POLICY_URL
    if (url.startsWith("https://")) TextButton({
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }.onFailure { vm.error.value = "No se pudo abrir la política de privacidad" }
    }, modifier = Modifier.testTag("privacy_policy")) { Text("Política de privacidad") }
    else Text("Política de privacidad pendiente de publicar: esta compilación no tiene URL configurada.",
        style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("privacy_policy_missing"))
}
@Composable private fun Heading(text: String) = Text(text, style = MaterialTheme.typography.titleLarge)
@Composable private fun Field(label: String, value: String, change: (String) -> Unit, numeric: Boolean = true) {
    OutlinedTextField(value, change, label = { Text(label) }, modifier = Modifier.fillMaxWidth(), singleLine = true,
        shape = RoundedCornerShape(8.dp), colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = AppColors.line),
        keyboardOptions = KeyboardOptions(keyboardType = if(numeric) KeyboardType.Decimal else KeyboardType.Text))
}
@Composable private fun Choices(values: List<String>, current: Int, change: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        values.forEachIndexed { index, value -> FilterChip(current == index, { change(index) }, label = { Text(value) }) }
    }
}

@Composable fun ConvieneUI(vm: AppViewModel, activity: ComponentActivity, requestOverlay: () -> Unit, requestAccessibility: () -> Unit,
    requestNotifications: () -> Unit, requestLocation: () -> Unit, startCapture: () -> Unit) {
    val config by vm.config.collectAsStateWithLifecycle()
    val ledger by vm.ledger.collectAsStateWithLifecycle()
    val entitlement by vm.entitlement.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val nav = rememberNavController()
    var edit by remember { mutableStateOf<Editor?>(null) }
    var deletion by remember { mutableStateOf<Pair<String, String>?>(null) }
    val entry by nav.currentBackStackEntryAsState()
    val requestedTrip by vm.editTripId.collectAsStateWithLifecycle()
    LaunchedEffect(requestedTrip, ledger.trips) {
        requestedTrip?.let { id -> ledger.trips.firstOrNull { it.id == id }?.let { edit = Editor("trip", trip = it); vm.editTripId.value = null } }
    }
    Scaffold(bottomBar = {
        NavigationBar(containerColor = AppColors.canvas, tonalElevation = 0.dp, modifier = Modifier.border(BorderStroke(1.dp, AppColors.line))) {
            listOf("home" to "Inicio", "history" to "Finanzas", "parking" to "Auto", "settings" to "Ajustes", "premium" to "Premium").forEach { (route, label) ->
                val accent = when(route) { "home" -> AppColors.green; "history" -> AppColors.orange; "parking" -> AppColors.blue; "settings" -> AppColors.lilac; else -> AppColors.pink }
                NavigationBarItem(entry?.destination?.route == route, { nav.navigate(route) { popUpTo("home"); launchSingleTop = true } },
                    modifier = Modifier.testTag("nav_$route"),
                    colors = NavigationBarItemDefaults.colors(selectedIconColor = accent, selectedTextColor = AppColors.cream,
                        indicatorColor = accent.copy(alpha = 0.1f), unselectedIconColor = AppColors.muted, unselectedTextColor = AppColors.muted),
                    icon = { Icon(when(route) { "home" -> Icons.Filled.Radar; "history" -> Icons.Filled.AccountBalanceWallet; "parking" -> Icons.Filled.DirectionsCar; "settings" -> Icons.Filled.Tune; else -> Icons.Filled.WorkspacePremium }, null) },
                    label = { Text(label, fontSize = 12.sp) })
            }
        }
    }) { padding ->
        Box(Modifier.padding(padding)) {
            NavHost(nav, "home") {
                composable("home") { Home(vm, config, ledger, entitlement, { nav.navigate("settings") }, { edit = it }, requestOverlay, requestAccessibility, requestNotifications, startCapture) }
                composable("history") { History(config, ledger, { edit = it }, { id, kind -> deletion = id to kind }) }
                composable("settings") { SettingsPage(vm, config) }
                composable("parking") { ParkingPage(vm, activity, requestLocation) }
                composable("premium") { PremiumPage(vm, activity, entitlement) }
            }
        }
    }
    edit?.let { editor -> RecordEditor(editor, config, vm, onDismiss = { edit = null }) }
    deletion?.let { (id, kind) -> AlertDialog(onDismissRequest = { deletion = null }, title = { Text("¿Eliminar registro?") }, text = { Text("Esta acción no se puede deshacer.") },
        confirmButton = { TextButton({ vm.action(false) { vm.repository.delete(id, kind) }; deletion = null }) { Text("Eliminar") } }, dismissButton = { TextButton({ deletion = null }) { Text("Cancelar") } }) }
    error?.let { AlertDialog(onDismissRequest = { vm.error.value = null }, title = { Text("Conviene") }, text = { Text(it) }, confirmButton = { TextButton({ vm.error.value = null }) { Text("Entendido") } }) }
}

@Composable private fun Home(vm: AppViewModel, config: DriverConfig, ledger: Ledger, entitlement: Entitlement, settings: () -> Unit, edit: (Editor) -> Unit,
    overlay: () -> Unit, accessibility: () -> Unit, notifications: () -> Unit, capture: () -> Unit) {
    val active by vm.radar.active.collectAsStateWithLifecycle()
    val message by vm.radar.message.collectAsStateWithLifecycle()
    val evaluations by vm.radar.evaluations.collectAsStateWithLifecycle()
    val capturing by vm.radar.capturing.collectAsStateWithLifecycle()
    val nativeCapture by vm.radar.nativeCaptureAvailable.collectAsStateWithLifecycle()
    val ocrStatus by vm.radar.ocrStatus.collectAsStateWithLifecycle()
    val consent by vm.screenReadingConsent.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var permissionsExpanded by rememberSaveable { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while(true) { delay(1000); now = System.currentTimeMillis() } }
    val today = day(now)
    val trips = ledger.trips.filter { it.evaluation.offer.country == config.country && day(it.finishedAt ?: it.evaluation.offer.timestamp) == today }
    val expenses = ledger.expenses.filter { it.country == config.country && day(it.timestamp) == today }
    val extras = ledger.extras.filter { it.country == config.country && day(it.timestamp) == today }
    val report = Finance.summarize(trips, expenses, extras)
    val shift = ledger.shifts.firstOrNull { it.endedAt == null }
    Page {
        PageTitle("Conviene", "RADAR DE VIAJES", AppColors.green)
        Text("${if(config.country == Country.MX) "México" else "Chile"} · ${config.country.currency} · Análisis local", color = AppColors.muted)
        if (!config.configured) Panel {
            Heading("Prepara tu primera oferta")
            Text("Define vehículo, costos y mínimos. El contenido de otras apps se procesa en este teléfono; no se envían capturas al servidor.")
            ActionButton(settings) { Text("Configurar vehículo y metas") }
        }
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if(active) "{ En marcha }" else "{ Tu próxima ruta }", color = AppColors.green, style = MaterialTheme.typography.labelMedium)
                    Text(if (active) "Radar activo" else "Radar detenido", style = MaterialTheme.typography.headlineSmall)
                }
                OutlinedIconButton(onClick = { if(active) vm.stopRadar() else vm.startRadar() }, enabled = config.configured,
                    modifier = Modifier.size(72.dp).testTag("radar_control"),
                    border = BorderStroke(2.dp, Brush.linearGradient(if(active) listOf(MaterialTheme.colorScheme.error, AppColors.orange) else listOf(Color(0xff0ae448), AppColors.green))),
                    colors = IconButtonDefaults.outlinedIconButtonColors(contentColor = if(active) MaterialTheme.colorScheme.error else AppColors.cream)) {
                    Icon(if(active) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                        contentDescription = if(active) "Detener radar" else "Iniciar radar", modifier = Modifier.size(36.dp))
                }
            }
            Text(message, color = AppColors.muted, style = MaterialTheme.typography.bodySmall)
            Text("Una oferta visible. Todos los datos para decidir.", style = MaterialTheme.typography.bodyMedium)
            OutlinedButton({ vm.startRadar(true) }, enabled = config.configured) { Text("Simular oferta sin suscripción") }
            if (!entitlement.permitsAnalysis(now)) Text("Activa tu prueba desde Premium para analizar ofertas reales.", color = MaterialTheme.colorScheme.primary)
        }
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Permisos y lectura", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton({ permissionsExpanded = !permissionsExpanded }) { Text(if(permissionsExpanded) "Ocultar" else "Revisar") }
            }
            Text(if(consent && Settings.canDrawOverlays(context) && accessibilityEnabled(context)) "Permisos principales concedidos" else "Revisa los permisos para ver las ofertas", color = AppColors.muted, style = MaterialTheme.typography.bodySmall)
            if(permissionsExpanded) {
                Text("Con el radar activo, accesibilidad lee texto y, en Android 11 o superior, puede tomar capturas de las plataformas habilitadas para analizarlas en el teléfono. No se guardan ni se envían imágenes. La captura manual autorizada está disponible como alternativa.")
                Text(if(nativeCapture) "Captura por accesibilidad habilitada" else "Captura por accesibilidad no disponible; usa la alternativa manual o reactiva el servicio")
                Text("Lectura: $ocrStatus", style = MaterialTheme.typography.bodySmall)
                OutlinedButton(overlay) { Text("Overlay: ${if(Settings.canDrawOverlays(context)) "concedido" else "pendiente"}") }
                OutlinedButton(accessibility) { Text("Accesibilidad: ${if(accessibilityEnabled(context)) "concedida" else "pendiente"}") }
                OutlinedButton(notifications) { Text("Permitir notificaciones") }
                OutlinedButton(capture, enabled = active && !capturing) { Text(if(capturing) "OCR activo" else "Autorizar sesión OCR") }
            }
            if(consent) {
                Text("Aviso de lectura aceptado. Puedes retirarlo cuando quieras; el radar y la captura se detienen.", style = MaterialTheme.typography.bodySmall)
                OutlinedButton({ vm.revokeScreenReadingConsent() }, modifier = Modifier.testTag("revoke_screen_reading")) { Text("Retirar consentimiento de lectura") }
            } else Text("Aviso de lectura pendiente: se muestra al pulsar Accesibilidad. Sin aceptarlo no se lee ni se captura la pantalla.", style = MaterialTheme.typography.bodySmall)
        }
        evaluations.forEach { EvaluationPanel(it.evaluation) }
        Panel {
            Text("{ Tu día en números }", color = AppColors.orange, style = MaterialTheme.typography.labelLarge)
            MetricTile("Utilidad estimada", money(report.estimatedNet, config.country), color = AppColors.green)
            Text("Meta diaria: ${money(config.dailyGoal, config.country)}", color = AppColors.muted)
            LinearProgressIndicator(progress = { if(config.dailyGoal.signum() > 0) report.estimatedNet.divide(config.dailyGoal, java.math.MathContext.DECIMAL64).toFloat().coerceIn(0f, 1f) else 0f }, modifier = Modifier.fillMaxWidth())
            Text("Por km: ${money(report.perKm, config.country)} · Por hora en viaje: ${money(report.perHour, config.country)}")
            Text("Completados: ${report.completedTrips} · Evaluados hoy: ${ledger.offers.count { it.offer.country == config.country && day(it.offer.timestamp) == today }}")
            Text("Energía estimada: ${money(trips.filter { it.status == TripStatus.COMPLETED }.fold(BigDecimal.ZERO) { a,t -> a + (t.evaluation.energyCost ?: BigDecimal.ZERO) }, config.country)}")
        }
        Panel {
            Text(if(shift == null) "Jornada sin iniciar" else "Jornada activa · ${(now - shift.startedAt) / 60_000} min")
            val shiftTrips = if(shift == null) emptyList() else ledger.trips.filter { it.shiftId == shift.id }
            val measuredMillis = shiftTrips.sumOf { t ->
                val start = t.startedAt
                val end = t.finishedAt ?: now.takeIf { t.status == TripStatus.ACTIVE }
                if(start != null && end != null && end > start) end - start else 0L
            }
            Text("Tiempo registrado en viajes: ${measuredMillis / 60_000} min")
            Text("Completa los estados En curso y Completado para medirlo; la duración de una oferta es solo una estimación.", style = MaterialTheme.typography.bodySmall)
            ActionButton({ vm.action { vm.repository.toggleShift() } }) { Text(if(shift == null) "Iniciar turno" else "Finalizar turno") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionButton({ edit(Editor("expense")) }, enabled = config.configured) { Text("+ Gasto") }
            ActionButton({ edit(Editor("trip")) }, enabled = config.configured) { Text("+ Viaje") }
        }
        OutlinedButton({ edit(Editor("extra")) }, enabled = config.configured) { Text("+ Propina o bono adicional") }
        Heading("Últimas ofertas")
        if(ledger.offers.none { it.offer.country == config.country }) Text("Todavía no hay ofertas guardadas. Aparecerán al detectar una solicitud de viaje.", color = AppColors.muted)
        ledger.offers.filter { it.offer.country == config.country }.take(10).forEach { value -> Panel {
            Text("${value.offer.platform.label} · ${date(value.offer.timestamp)}")
            Text("${value.level.label()} · ${money(value.offeredPerKm, config.country)}/km", color = value.level.color())
            if(!value.ratedOnOfferedPayment) Text("Semáforo histórico calculado sobre utilidad neta")
            TextButton({ vm.action { vm.repository.pending(value) } }) { Text("Guardar viaje pendiente") }
        } }
    }
}

@Composable private fun EvaluationPanel(value: Evaluation) = Panel {
    Text("${value.offer.platform.label} · Oferta ${money(value.offer.fare, value.offer.country)}")
    Text("${if(value.offer.simulated) "SIMULACIÓN · " else ""}${value.level.label()}", color = value.level.color(), fontWeight = FontWeight.Bold)
    Heading("${money(value.offeredPerKm, value.offer.country)}/km")
    if(!value.distanceOnly) Text("${money(value.offeredPerHour, value.offer.country)}/h")
    Text("Neta estimada: ${money(value.net, value.offer.country)}")
    Text("Total: ${value.offer.totalKm?.let { "%.1f".format(it) } ?: "—"} km (recogida + trayecto)")
    if(value.offer.platform == Platform.INDRIVE) {
        Text("${value.offer.paymentMethod.label} · ${value.offer.serviceType.label}")
        Text("inDrive no muestra tiempo. Evaluación por kilómetro.", style = MaterialTheme.typography.bodySmall)
        value.reasons.forEach { Text(it.description, color = value.level.color()) }
    } else Text("Tiempo total: ${value.offer.totalMinutes?.let { "%.0f".format(it) } ?: "—"} min")
    if(value.level == Level.UNKNOWN && value.reasons.isEmpty()) Text("Faltan datos fiables de la oferta.")
}

@Composable internal fun AdvancedSettingsPage(vm: AppViewModel, config: DriverConfig) {
    var draft by remember(config) { mutableStateOf(config) }
    var saved by remember { mutableStateOf(false) }
    Page {
        PageTitle("Vehículo y reglas", "A TU MEDIDA", AppColors.lilac)
        Text("Usa punto o coma decimal, sin separadores de miles. Cambiar estos valores conserva los cálculos anteriores.")
        Choices(listOf("México · MXN", "Chile · CLP"), Country.entries.indexOf(draft.country)) { index ->
            draft = draft.copy(country = Country.entries[index], enabled = if(index == 1) draft.enabled - Platform.DIDI else draft.enabled)
        }
        Choices(listOf("Regular", "Premium", "Diésel", "Gas", "Eléctrico"), draft.energy.ordinal) { draft = draft.copy(energy = Energy.entries[it]) }
        DecimalField("Precio por ${if(draft.energy == Energy.ELECTRIC) "kWh" else "litro"}", draft.energyPrice) { draft = draft.copy(energyPrice = it) }
        DoubleField("Rendimiento (${if(draft.energy == Energy.ELECTRIC) "km/kWh" else "km/L"})", draft.efficiency) { draft = draft.copy(efficiency = it) }
        DecimalField("Mantenimiento por km", draft.maintenancePerKm) { draft = draft.copy(maintenancePerKm = it) }
        DecimalField("Meta neta diaria", draft.dailyGoal) { draft = draft.copy(dailyGoal = it) }
        Panel {
            Text("Semáforo sobre pago ofrecido, antes de costos. Uber y DiDi requieren mínimos por km y hora; inDrive usa solo km.")
            DecimalField("Verde por km", draft.greenKm) { draft = draft.copy(greenKm = it) }
            DecimalField("Verde por hora (Uber/DiDi)", draft.greenHour) { draft = draft.copy(greenHour = it) }
            DecimalField("Amarillo por km", draft.yellowKm) { draft = draft.copy(yellowKm = it) }
            DecimalField("Amarillo por hora (Uber/DiDi)", draft.yellowHour) { draft = draft.copy(yellowHour = it) }
            DoubleField("Máxima recogida para verde (km)", draft.maxPickupKm) { draft = draft.copy(maxPickupKm = it) }
            Text("Verde cumple ambos mínimos verdes y recogida; amarillo cumple ambos mínimos amarillos.")
        }
        Panel {
            Text("Apps monitoreadas · lectura pendiente de validación real")
            Platform.entries.filter { draft.country != Country.CL || it != Platform.DIDI }.forEach { platform ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(platform in draft.enabled, { checked -> draft = draft.copy(enabled = if(checked) draft.enabled + platform else draft.enabled - platform) })
                    Text(platform.label)
                }
                DecimalField("${platform.label}: comisión a descontar (%)", (draft.commissions[platform] ?: BigDecimal.ZERO) * BigDecimal(100)) { draft = draft.copy(commissions = draft.commissions + (platform to it.divide(BigDecimal(100)))) }
                Text("Base del pago de ${platform.label}")
                Row(Modifier.horizontalScroll(rememberScrollState())) {FareBasis.entries.forEach {basis->
                    FilterChip((draft.fareBases[platform] ?: FareBasis.UNKNOWN)==basis,{draft=draft.copy(fareBases=draft.fareBases+(platform to basis))},label={Text(when(basis){FareBasis.UNKNOWN->"Sin confirmar";FareBasis.DRIVER_PAYMENT->"Ya descuenta comisión";FareBasis.GROSS_BEFORE_COMMISSION->"Antes de comisión"})})
                }}
            }
            Text("Deja comisión en 0 si la oferta ya muestra lo que recibes. No agregues peajes reembolsables a la ganancia.")
        }
        if(Platform.INDRIVE in draft.enabled) Panel {
            Text("inDrive · Tus preferencias", style = MaterialTheme.typography.titleMedium)
            Text("Formas de pago aceptadas")
            PaymentMethod.entries.filter { it != PaymentMethod.UNKNOWN }.forEach { method ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(method in draft.inDrivePayments, { checked -> draft = draft.copy(inDrivePayments = if(checked) draft.inDrivePayments + method else draft.inDrivePayments - method) },
                        modifier = Modifier.testTag("indrive_payment_${method.name}"))
                    Text(method.label)
                }
            }
            Text("Tipos de servicio aceptados")
            ServiceType.entries.filter { it != ServiceType.UNKNOWN }.forEach { service ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(service in draft.inDriveServices, { checked -> draft = draft.copy(inDriveServices = if(checked) draft.inDriveServices + service else draft.inDriveServices - service) },
                        modifier = Modifier.testTag("indrive_service_${service.name}"))
                    Text(service.label)
                }
            }
            Text("Viaje y Viaje+ son opciones independientes. Una oferta fuera de tus preferencias será No conviene. Si no se identifica un dato necesario, se indicará como desconocido.", style = MaterialTheme.typography.bodySmall)
            Text("inDrive no muestra duración: se usan tus mínimos por km y recogida; no se inventan minutos ni pago por hora.", style = MaterialTheme.typography.bodySmall)
        }
        Text("Duración del overlay: ${draft.overlaySeconds} s")
        Text("El cuadro permanece estable durante ese intervalo entre capturas visuales. Puedes arrastrarlo; al moverlo el intervalo comienza de nuevo.")
        Slider(draft.overlaySeconds.toFloat(), { draft = draft.copy(overlaySeconds = it.toInt()) }, valueRange = 3f..60f, steps = 56)
        runCatching {
            val previewFare = if(draft.country == Country.MX) decimal("150") else decimal("10000")
            val platform = draft.enabled.first()
            Profitability.evaluate(Offer(platform = platform, country = draft.country, fare = previewFare, pickupKm = 1.0, tripKm = 9.0,
                pickupMinutes = if(platform == Platform.INDRIVE) null else 2.0, tripMinutes = if(platform == Platform.INDRIVE) null else 18.0, simulated = true,
                paymentMethod = if(platform == Platform.INDRIVE) draft.inDrivePayments.first() else PaymentMethod.UNKNOWN,
                serviceType = if(platform == Platform.INDRIVE) draft.inDriveServices.first() else ServiceType.UNKNOWN), draft)
        }.getOrNull()?.let { preview ->
            Text("Vista previa con oferta ficticia de ${money(preview.offer.fare, draft.country)} · 10 km${if(preview.distanceOnly) " · Sin tiempo disponible" else " · 20 min"}")
            EvaluationPanel(preview)
        }
        Text("Mueve la tarjeta desde su cabecera al simular una oferta. La posición se guarda automáticamente.")
        ActionButton({ vm.saveConfig(draft) { saved = true } }, modifier = Modifier.fillMaxWidth()) { Text("Guardar configuración") }
        if(saved) Text("Configuración guardada")
        Text("Rendimiento real: divide los kilómetros desde la última carga completa entre los litros de la siguiente carga completa. Registra ambas cargas y sus odómetros en Finanzas.")
        PrivacyPolicyLink(vm)
    }
}

@Composable private fun DecimalField(label: String, value: BigDecimal, change: (BigDecimal) -> Unit) {
    var raw by remember { mutableStateOf(value.toPlainString()) }
    var invalid by remember { mutableStateOf(false) }
    OutlinedTextField(raw, { raw = it; val parsed = it.replace(',', '.').toBigDecimalOrNull(); invalid = parsed == null; change(parsed ?: BigDecimal("-1")) },
        label = { Text(label) }, isError = invalid, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp),
        colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = AppColors.line), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
}
@Composable private fun DoubleField(label: String, value: Double, change: (Double) -> Unit) {
    var raw by remember { mutableStateOf(value.toString()) }
    Field(label, raw, { raw = it; change(it.replace(',', '.').toDoubleOrNull() ?: Double.NaN) })
}

data class Editor(val kind: String, val trip: Trip? = null, val expense: Expense? = null, val extra: ExtraIncome? = null)

@Composable private fun RecordEditor(editor: Editor, config: DriverConfig, vm: AppViewModel, onDismiss: () -> Unit) {
    val trip = editor.trip
    var amount by remember { mutableStateOf((trip?.finalIncome ?: editor.expense?.amount ?: editor.extra?.amount)?.toPlainString() ?: "") }
    var km by remember { mutableStateOf(trip?.evaluation?.offer?.tripKm?.toString() ?: "") }
    var pickupKm by remember { mutableStateOf(trip?.evaluation?.offer?.pickupKm?.toString() ?: "0") }
    var minutes by remember { mutableStateOf(trip?.evaluation?.offer?.tripMinutes?.toString() ?: "") }
    var pickupMin by remember { mutableStateOf(trip?.evaluation?.offer?.pickupMinutes?.toString() ?: "0") }
    var notes by remember { mutableStateOf(trip?.notes ?: editor.expense?.notes ?: editor.extra?.notes ?: "") }
    var quantity by remember { mutableStateOf(editor.expense?.quantity?.toString() ?: "") }
    var odometer by remember { mutableStateOf(editor.expense?.odometer?.toString() ?: "") }
    var category by remember { mutableStateOf(editor.expense?.category ?: ExpenseCategory.FUEL) }
    var platform by remember { mutableStateOf(trip?.evaluation?.offer?.platform ?: config.enabled.firstOrNull() ?: Platform.UBER) }
    var payment by remember { mutableStateOf(trip?.evaluation?.offer?.paymentMethod ?: PaymentMethod.UNKNOWN) }
    var service by remember { mutableStateOf(trip?.evaluation?.offer?.serviceType ?: ServiceType.UNKNOWN) }
    var status by remember { mutableStateOf(trip?.status ?: TripStatus.COMPLETED) }
    var at by remember { mutableStateOf(date(trip?.finishedAt ?: if(trip?.status == TripStatus.ACTIVE || trip?.status == TripStatus.PENDING) System.currentTimeMillis() else trip?.evaluation?.offer?.timestamp ?: editor.expense?.timestamp ?: editor.extra?.timestamp ?: System.currentTimeMillis())) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(when(editor.kind) { "trip" -> "Viaje"; "expense" -> "Gasto"; else -> "Ingreso adicional" }) },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("${config.country.currency} · No incluyas aquí reembolsos de peajes como ingreso. Evita registrar propinas ya incluidas en el viaje.")
            Field(if(editor.kind == "trip") "Ingreso final recibido (sin comisión)" else "Importe", amount, { amount = it })
            Field("Fecha: yyyy-MM-dd HH:mm", at, { at = it }, false)
            if(editor.kind == "trip") {
                val platforms = Platform.entries.filter { config.country != Country.CL || it != Platform.DIDI }
                Choices(platforms.map { it.label }, platforms.indexOf(platform)) { platform = platforms[it] }
                Choices(listOf("Pendiente", "En curso", "Completado", "Cancelado"), status.ordinal) { status = TripStatus.entries[it] }
                Field("Recogida km", pickupKm, { pickupKm = it }); Field("Trayecto km", km, { km = it })
                Field(if(platform == Platform.INDRIVE) "Recogida min (opcional)" else "Recogida min", pickupMin, { pickupMin = it })
                Field(if(platform == Platform.INDRIVE) "Trayecto min (opcional)" else "Trayecto min", minutes, { minutes = it })
                if(platform == Platform.INDRIVE) {
                    Text("Si no conoces la duración, deja el trayecto en blanco. No se calculará el pago por hora.")
                    Text("Forma de pago")
                    Choices(PaymentMethod.entries.map { it.label }, payment.ordinal) { payment = PaymentMethod.entries[it] }
                    Text("Tipo de servicio")
                    Choices(ServiceType.entries.map { it.label }, service.ordinal) { service = ServiceType.entries[it] }
                }
                if(trip != null) Text("Conserva los costos y reglas aplicados al detectar el viaje.")
            }
            if(editor.kind == "expense") {
                Choices(listOf("Energía", "Mantenimiento", "Peaje", "Lavado", "Alimentos", "Otro"), category.ordinal) { category = ExpenseCategory.entries[it] }
                if(category == ExpenseCategory.FUEL) {
                    Field("Cantidad de litros o kWh (opcional)", quantity, { quantity = it })
                    Field("Odómetro km (opcional)", odometer, { odometer = it })
                }
            }
            Field("Notas", notes, { notes = it }, false)
        } },
        confirmButton = { TextButton({ vm.action {
            val timestamp = LocalDateTime.parse(at, dateFormat).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            require(timestamp <= System.currentTimeMillis() + 60_000) { "La fecha no puede estar en el futuro" }
            when(editor.kind) {
                "expense" -> vm.repository.expense(Expense(editor.expense?.id ?: java.util.UUID.randomUUID().toString(), config.country, category, decimalInput(amount), timestamp,
                    quantity.takeIf { category == ExpenseCategory.FUEL && it.isNotBlank() }?.let { decimalInput(it).toDouble() }, odometer.takeIf { category == ExpenseCategory.FUEL && it.isNotBlank() }?.let { decimalInput(it).toDouble() }, notes))
                "extra" -> vm.repository.extra(ExtraIncome(editor.extra?.id ?: java.util.UUID.randomUUID().toString(), config.country, decimalInput(amount), notes, timestamp))
                else -> {
                    val final = amount.takeIf { it.isNotBlank() }?.let(::decimalInput)
                    require(status != TripStatus.COMPLETED || final?.signum() == 1) { "Confirma el ingreso final positivo" }
                    val noTime = platform == Platform.INDRIVE && minutes.isBlank() && (pickupMin.isBlank() || decimalInput(pickupMin).signum() == 0)
                    val offer = Offer(id = trip?.evaluation?.offer?.id ?: java.util.UUID.randomUUID().toString(), platform = platform, country = config.country,
                        fare = trip?.evaluation?.offer?.fare ?: final ?: BigDecimal.ZERO, pickupKm = decimalInput(pickupKm).toDouble(), tripKm = decimalInput(km).toDouble(),
                        pickupMinutes = if(noTime) null else decimalInput(pickupMin).toDouble(), tripMinutes = if(noTime) null else decimalInput(minutes).toDouble(),
                        timestamp = trip?.evaluation?.offer?.timestamp ?: timestamp,
                        paymentMethod = if(platform == Platform.INDRIVE) payment else PaymentMethod.UNKNOWN,
                        serviceType = if(platform == Platform.INDRIVE) service else ServiceType.UNKNOWN)
                    require(listOfNotNull(offer.pickupKm, offer.tripKm, offer.pickupMinutes, offer.tripMinutes).all { it.isFinite() && it >= 0 } &&
                        offer.totalKm!! > 0 && (noTime || (offer.totalMinutes ?: 0.0) > 0)) { "Revisa distancias y tiempos" }
                    val snapshot = trip?.evaluation?.config ?: config.copy(commissions = config.commissions + (platform to BigDecimal.ZERO))
                    val evaluation = Profitability.evaluate(offer, snapshot)
                    vm.repository.trip(Trip(id = trip?.id ?: offer.id, evaluation = evaluation, status = status, finalIncome = final,
                        startedAt = trip?.startedAt ?: timestamp.takeIf { status == TripStatus.ACTIVE || status == TripStatus.COMPLETED },
                        finishedAt = timestamp.takeIf { status == TripStatus.COMPLETED || status == TripStatus.CANCELLED },
                        shiftId = trip?.shiftId ?: vm.ledger.value.shifts.firstOrNull { it.endedAt == null }?.id, notes = notes))
                }
            }
            onDismiss()
        } }) { Text("Guardar") } }, dismissButton = { TextButton(onDismiss) { Text("Cancelar") } })
}

@Composable private fun History(config: DriverConfig, ledger: Ledger, edit: (Editor) -> Unit, delete: (String, String) -> Unit) {
    var range by rememberSaveable { mutableIntStateOf(0) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val today = LocalDate.now()
    var fromText by rememberSaveable { mutableStateOf(today.toString()) }
    var toText by rememberSaveable { mutableStateOf(today.toString()) }
    val from = when(range) { 0 -> today; 1 -> today.with(java.time.DayOfWeek.MONDAY); 2 -> today.withDayOfMonth(1); else -> runCatching { LocalDate.parse(fromText) }.getOrNull() }
    val to = if(range == 3) runCatching { LocalDate.parse(toText) }.getOrNull() else today
    fun included(at: Long) = from != null && to != null && !day(at).isBefore(from) && !day(at).isAfter(to)
    val trips = ledger.trips.filter { it.evaluation.offer.country == config.country && included(it.finishedAt ?: it.evaluation.offer.timestamp) }
    val expenses = ledger.expenses.filter { it.country == config.country && included(it.timestamp) }
    val extras = ledger.extras.filter { it.country == config.country && included(it.timestamp) }
    val report = Finance.summarize(trips, expenses, extras)
    Page {
        PageTitle("Finanzas · ${config.country.currency}", "CADA KILÓMETRO CUENTA", AppColors.orange)
        Choices(listOf("Hoy", "Semana", "Mes", "Personalizado"), range) { range = it }
        if(range == 3) {
            Field("Desde yyyy-MM-dd", fromText, { fromText = it }, false); Field("Hasta yyyy-MM-dd", toText, { toText = it }, false)
            if(from == null || to == null || from.isAfter(to)) Text("Revisa el rango de fechas", color = MaterialTheme.colorScheme.error)
        }
        Panel {
            MetricTile("Ingresos recibidos", money(report.income, config.country), color = AppColors.cream)
            Text("Costos estimados: ${money(report.estimatedCosts, config.country)}", color = AppColors.muted)
            MetricTile("Utilidad estimada", money(report.estimatedNet, config.country), color = AppColors.green)
            HorizontalDivider()
            Text("Gastos registrados: ${money(report.expenses, config.country)}")
            MetricTile("Resultado de caja", money(report.cashNet, config.country), color = AppColors.orange)
            Text("Son dos perspectivas distintas: los gastos reales no se restan otra vez de la utilidad estimada.", style = MaterialTheme.typography.bodySmall)
            Text("${report.completedTrips} viajes completados · ${"%.1f".format(report.totalKm)} km · ${if(report.completeDurations) "${report.totalMinutes.toInt()} min" else "Duración incompleta"}")
            if(!report.completeDurations) Text("Solo se suman los minutos conocidos. Pago por hora no disponible: hay viajes sin duración.", style = MaterialTheme.typography.bodySmall)
            Text("${money(report.perKm, config.country)}/km · ${money(report.perHour, config.country)}/h en viaje")
        }
        Heading("Utilidad y costo estimado por día")
        val days = (trips.map { day(it.finishedAt ?: it.evaluation.offer.timestamp) } + extras.map { day(it.timestamp) }).distinct().sorted()
        if(days.isEmpty()) Text("Sin viajes completados en este período")
        else Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Bottom) {
            val summaries = days.map { d -> Finance.summarize(trips.filter { day(it.finishedAt ?: it.evaluation.offer.timestamp) == d }, emptyList(), extras.filter { day(it.timestamp) == d }) }
            val max = summaries.maxOf { maxOf(it.income.toFloat(), it.estimatedCosts.toFloat(), 1f) }
            days.forEachIndexed { index, d ->
                val s = summaries[index]
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(80.dp)) {
                    Text(money(s.estimatedNet, config.country), fontSize = 10.sp)
                    Box(Modifier.width(36.dp).height((s.estimatedNet.abs().toFloat() / max * 100).coerceIn(2f, 120f).dp).background(if(s.estimatedNet.signum() >= 0) Color(0xff10b981) else Color(0xffef4444)))
                    Box(Modifier.width(36.dp).height((s.estimatedCosts.toFloat() / max * 100).coerceIn(2f, 120f).dp).background(Color(0xfff59e0b)))
                    Text("${d.dayOfMonth}/${d.monthValue}", fontSize = 12.sp)
                }
            }
        }
        Text("Verde/rojo: utilidad estimada · Ámbar: costos estimados", fontSize = 12.sp)
        Choices(listOf("Viajes", "Gastos", "Adicionales", "Ofertas"), tab) { tab = it }
        when(tab) {
            0 -> { if(trips.isEmpty()) Text("Sin viajes registrados"); trips.forEach { t -> Panel {
                Text("${t.evaluation.offer.platform.label} · ${date(t.finishedAt ?: t.evaluation.offer.timestamp)}")
                Text("${listOf("Pendiente de confirmar", "En curso", "Completado", "Cancelado")[t.status.ordinal]} · ${money(t.finalIncome, config.country)}")
                Row { TextButton({ edit(Editor("trip", trip = t)) }) { Text("Editar / confirmar") }; TextButton({ delete(t.id, "trip") }) { Text("Eliminar") } }
            } } }
            1 -> { if(expenses.isEmpty()) Text("Sin gastos"); expenses.forEach { e -> Panel {
                Text("${listOf("Energía", "Mantenimiento", "Peaje", "Lavado", "Alimentos", "Otro")[e.category.ordinal]} · ${money(e.amount, config.country)}")
                Text("${date(e.timestamp)} · ${e.notes}")
                e.quantity?.let { Text("Cantidad: $it · precio/unidad: ${money(e.amount.divide(BigDecimal.valueOf(it), java.math.MathContext.DECIMAL64), config.country)}") }
                e.odometer?.let { Text("Odómetro: $it km") }
                Row { TextButton({ edit(Editor("expense", expense = e)) }) { Text("Editar") }; TextButton({ delete(e.id, "expense") }) { Text("Eliminar") } }
            } } }
            2 -> { if(extras.isEmpty()) Text("Sin ingresos adicionales"); extras.forEach { e -> Panel {
                Text("${money(e.amount, config.country)} · ${e.notes}"); Text(date(e.timestamp))
                Row { TextButton({ edit(Editor("extra", extra = e)) }) { Text("Editar") }; TextButton({ delete(e.id, "extra") }) { Text("Eliminar") } }
            } } }
            else -> ledger.offers.filter { it.offer.country == config.country && included(it.offer.timestamp) }.forEach { e -> Panel {
                Text("${date(e.offer.timestamp)} · ${e.offer.platform.label}")
                Text("${e.level.label()} · ${money(e.perKm, config.country)}/km", color = e.level.color())
                TextButton({ delete(e.offer.id, "offer") }) { Text("Eliminar oferta") }
            } }
        }
    }
}

@Composable private fun ParkingPage(vm: AppViewModel, activity: Activity, requestLocation: () -> Unit) {
    val parking by vm.parking.collectAsStateWithLifecycle()
    var saving by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { saving = false } }
    Page {
        PageTitle("¿Dónde estacioné?", "TU AUTO, A MANO", AppColors.blue)
        Text("Guarda una ubicación manualmente. No seguimos tus recorridos ni enviamos la ubicación al servidor.")
        ActionButton(requestLocation) { Text("Permitir ubicación al usar la app") }
        ActionButton({ vm.action {
            require(ContextCompat.checkSelfPermission(activity, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED || ContextCompat.checkSelfPermission(activity, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) { "Concede ubicación primero" }
            val manager = activity.getSystemService(LocationManager::class.java)
            val provider = if(ContextCompat.checkSelfPermission(activity, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED && manager.isProviderEnabled(LocationManager.GPS_PROVIDER)) LocationManager.GPS_PROVIDER else LocationManager.NETWORK_PROVIDER
            require(manager.isProviderEnabled(provider)) { "Activa la ubicación del teléfono" }
            saving = true
            @Suppress("MissingPermission")
            if(Build.VERSION.SDK_INT >= 30) manager.getCurrentLocation(provider, null, activity.mainExecutor) { location ->
                saving = false
                if(location == null) vm.error.value = "No se obtuvo una ubicación; intenta al aire libre"
                else vm.action { vm.prefs.saveParking(Parking(location.latitude, location.longitude, System.currentTimeMillis())) }
            } else {
                val listener = object : android.location.LocationListener {
                    override fun onLocationChanged(location: android.location.Location) { saving = false; manager.removeUpdates(this); vm.action { vm.prefs.saveParking(Parking(location.latitude, location.longitude, System.currentTimeMillis())) } }
                    @Deprecated("Deprecated in Java") override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                    override fun onProviderEnabled(provider: String) {}
                    override fun onProviderDisabled(provider: String) { saving = false; manager.removeUpdates(this) }
                }
                manager.requestSingleUpdate(provider, listener, Looper.getMainLooper())
                Handler(Looper.getMainLooper()).postDelayed({ manager.removeUpdates(listener); if(saving) { saving = false; vm.error.value = "No se obtuvo ubicación; vuelve a intentar" } }, 20_000)
            }
        } }, enabled = !saving) { Text(if(saving) "Buscando ubicación…" else "Guardar dónde estacioné") }
        parking?.let { p -> Panel {
            Text("Guardado: ${date(p.savedAt)}")
            Text("${"%.5f".format(p.latitude)}, ${"%.5f".format(p.longitude)}")
            OutlinedButton({ runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:${p.latitude},${p.longitude}?q=${p.latitude},${p.longitude}(Auto)"))) }.onFailure { vm.error.value = "Instala una aplicación de mapas para navegar" } }) { Text("Abrir en mapas") }
            TextButton({ vm.action(false) { vm.prefs.saveParking(null) } }) { Text("Borrar ubicación") }
        } } ?: Text("Todavía no has guardado una ubicación")
    }
}

@Composable private fun PremiumPage(vm: AppViewModel, activity: Activity, entitlement: Entitlement) {
    val plans by vm.subscriptions.plans.collectAsStateWithLifecycle()
    val message by vm.subscriptions.message.collectAsStateWithLifecycle()
    val busy by vm.subscriptions.busy.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf<com.fadetechs.conviene.billing.Plan?>(null) }
    Page {
        PageTitle("Conviene Premium", "MÁS CLARIDAD EN CADA VIAJE", AppColors.pink)
        if(BuildConfig.DEBUG) Panel {
            Text("Premium de desarrollo", fontWeight = FontWeight.Bold)
            Text("Simula Premium activo durante 24 horas sin Google Play. Radar, paneles y cálculos funcionan normalmente; las estadísticas usan tu servidor de desarrollo y requieren tu consentimiento. Este control no está disponible en release.")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if(entitlement.status == "DEVELOPMENT" && entitlement.permitsAnalysis(System.currentTimeMillis())) "Acceso dev activo" else "Activar acceso dev", Modifier.weight(1f))
                Switch(entitlement.status == "DEVELOPMENT" && entitlement.permitsAnalysis(System.currentTimeMillis()), { enabled ->
                    vm.action(false) {
                        vm.stopRadar()
                        vm.prefs.setDevelopmentAccess(enabled)
                    }
                }, modifier = Modifier.testTag("dev_premium"))
            }
            Text("Para renovar las 24 horas, desactívalo y vuelve a activarlo. La cuenta sigue iniciando sesión con Clerk.", style = MaterialTheme.typography.bodySmall)
        }
        if(entitlement.status=="MANUAL_ACTIVE") {
            Text("Acceso de tu cuenta activo hasta ${date(entitlement.expiresAt)}")
        }
        val accountAccessMessage by vm.accessMessage.collectAsStateWithLifecycle()
        OutlinedButton({vm.refreshAccountAccess()}) {Text("Actualizar acceso de mi cuenta")}
        if(accountAccessMessage.isNotBlank()) Text(accountAccessMessage,style=MaterialTheme.typography.bodySmall)
        if(!BuildConfig.PLAY_BILLING_ENABLED) {
            Text(when {entitlement.status=="MANUAL_ACTIVE" && entitlement.permitsAnalysis(System.currentTimeMillis())->"Estado: acceso de tu cuenta activo";entitlement.status=="DEVELOPMENT" && entitlement.permitsAnalysis(System.currentTimeMillis())->"Estado: Premium de desarrollo activo";else->"Estado: activa el acceso de desarrollo"})
            Text("Google Play deshabilitado. Puedes probar todas las funciones con datos reales, sin realizar compras.")
            Text("Servidor de estadísticas: ${BuildConfig.BILLING_API_URL.ifBlank { "pendiente de configurar" }}",style=MaterialTheme.typography.bodySmall)
            Text("Para contribuir: Ajustes → Cuenta y estadísticas → elige tu ciudad y acepta la contribución. Las ofertas simuladas no se envían al mercado.")
            PrivacyPolicyLink(vm)
            return@Page
        }
        Text("Análisis de ofertas, finanzas y herramientas completas. Plan mensual o anual; precios y elegibilidad proporcionados por Google Play.")
        val statusLabel = when(entitlement.status) {
            "DEVELOPMENT" -> "Premium de desarrollo (sin compra)"
            "MANUAL_ACTIVE" -> "Acceso de tu cuenta activo"
            "SUBSCRIPTION_STATE_ACTIVE" -> "Activa"
            "SUBSCRIPTION_STATE_IN_GRACE_PERIOD" -> "En período de gracia; revisa tu forma de pago"
            "SUBSCRIPTION_STATE_CANCELED" -> "Renovación cancelada; consulta tu vigencia"
            "SUBSCRIPTION_STATE_ON_HOLD" -> "Suspendida por pago pendiente"
            "SUBSCRIPTION_STATE_PAUSED" -> "Pausada"
            "SUBSCRIPTION_STATE_EXPIRED" -> "Vencida"
            "PENDING", "SUBSCRIPTION_STATE_PENDING" -> "Compra pendiente de completar"
            "INACTIVE" -> "Sin suscripción activa"
            else -> "Pendiente de verificar"
        }
        Text("Estado: $statusLabel")
        if(entitlement.expiresAt > 0) Text("Vigencia confirmada: ${date(entitlement.expiresAt)}")
        Text("Al terminar el acceso podrás consultar tus datos. Para nuevos análisis y registros necesitas una suscripción vigente.")
        if(plans.isEmpty()) Text("Planes no disponibles. La instalación debe tener acceso a Google Play y a los productos configurados.")
        plans.forEach { plan -> Panel {
            Heading(plan.title); Text(plan.price)
            Text(if(plan.hasTrial) "Incluye el periodo gratuito indicado si Google Play confirma tu elegibilidad." else "Sin prueba gratuita disponible para esta oferta.")
            ActionButton({ selected = plan }, enabled = !busy) { Text(if(plan.hasTrial) "Ver prueba y suscripción" else "Ver suscripción") }
        } }
        if(message.isNotBlank()) Text(message)
        OutlinedButton({ vm.subscriptions.connect() }, enabled = !busy) { Text(if(busy) "Verificando…" else "Restaurar / verificar compras") }
        TextButton({ runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/account/subscriptions?sku=conviene_premium&package=${activity.packageName}"))) }.onFailure { vm.error.value = "No se pudo abrir Google Play" } }) { Text("Administrar o cancelar en Google Play") }
        Text("Sin conexión: hasta 24 horas desde la última verificación, sin superar el vencimiento confirmado. Cancelar detiene la renovación; no elimina tus datos.", style = MaterialTheme.typography.bodySmall)
        PrivacyPolicyLink(vm)
    }
    selected?.let { plan -> AlertDialog(onDismissRequest = { selected = null }, title = { Text("Suscripción ${plan.title.lowercase()}") },
        text = { Text("${plan.price}\n${if(plan.hasTrial) "El periodo gratuito solo aplica si Google Play confirma tu elegibilidad. " else ""}${plan.renewal} Google Play muestra el cobro definitivo antes de confirmar.") },
        confirmButton = { TextButton({ vm.subscriptions.buy(activity, plan); selected = null }) { Text("Continuar en Google Play") } },
        dismissButton = { TextButton({ selected = null }) { Text("Cancelar") } }) }
}
