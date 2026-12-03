package com.fadetechs.conviene.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.fadetechs.conviene.core.*
import com.fadetechs.conviene.data.codec
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import java.math.BigDecimal

@Composable internal fun SettingsPage(vm: AppViewModel, config: DriverConfig) {
    var advanced by rememberSaveable { mutableStateOf(false) }
    var account by rememberSaveable { mutableStateOf(false) }
    if(account) {AccountSettings(vm) {account=false};return}
    Column {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal=16.dp), horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            FilterChip(!advanced,{ advanced=false },label={ Text("Configuración guiada") })
            FilterChip(advanced,{ advanced=true },label={ Text("Ajustes avanzados") })
            TextButton({account=true}) {Text("Cuenta y estadísticas")}
        }
        if(advanced) AdvancedSettingsPage(vm,config) else FinancialWizard(vm,config)
    }
}

@Composable private fun FinancialWizard(vm: AppViewModel, config: DriverConfig) {
    var encoded by rememberSaveable { mutableStateOf(codec.encodeToString(config)) }
    var touched by rememberSaveable {mutableStateOf(false)}
    val savedDraft by vm.prefs.wizardDraft.collectAsStateWithLifecycle(initialValue=null)
    val scope=rememberCoroutineScope()
    LaunchedEffect(config,savedDraft) { if(!touched) encoded=savedDraft ?: codec.encodeToString(config) }
    LaunchedEffect(encoded,touched) {if(touched) {kotlinx.coroutines.delay(400);vm.prefs.saveWizardDraft(encoded)}}
    var step by rememberSaveable { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var guidance by remember { mutableStateOf<CostGuidance?>(null) }
    var confirm by remember { mutableStateOf(false) }
    val market by vm.marketResults.collectAsStateWithLifecycle()
    val regions by vm.prefs.marketRegions.collectAsStateWithLifecycle(initialValue=initialRegions)
    var selectedRegion by rememberSaveable {mutableStateOf("")}
    LaunchedEffect(Unit){vm.loadRegions()}
    var selected by rememberSaveable { mutableStateOf(config.enabled.first().name) }
    var selectedService by rememberSaveable {mutableStateOf(ServiceType.UNKNOWN.name)}
    var servicePrice by rememberSaveable { mutableStateOf("1500") }
    var serviceKm by rememberSaveable { mutableStateOf("10000") }
    val draft=codec.decodeFromString<DriverConfig>(encoded)
    LaunchedEffect(draft.enabled) {if(draft.enabled.none {it.name==selected})selected=(draft.enabled.firstOrNull() ?: Platform.UBER).name}
    val invalid=remember {mutableStateMapOf<String,Boolean>()}
    fun change(value:DriverConfig) {
        if(value.country!=draft.country || value.efficiency!=draft.efficiency || value.energyPrice!=draft.energyPrice || value.maintenancePerKm!=draft.maintenancePerKm || value.planning!=draft.planning || value.dailyGoal!=draft.dailyGoal || value.commissions!=draft.commissions || value.fareBases!=draft.fareBases) {guidance=null}
        touched=true; encoded=codec.encodeToString(value); error=null
    }
    fun attempt(action:()->Unit) { try { require(invalid.values.none {it}) { "Corrige los campos marcados antes de continuar" }; action(); error=null } catch(e:IllegalArgumentException) { error=e.message ?: "Revisa los valores" } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        PageTitle("Vehículo y reglas","PASO ${step+1} DE 4",AppColors.lilac)
        LinearProgressIndicator(progress={ (step+1)/4f },modifier=Modifier.fillMaxWidth())
        Text(listOf("Mi vehículo","Mis gastos","Mis metas","Mis semáforos")[step],style=MaterialTheme.typography.headlineSmall)
        when(step) {
            0 -> {
                Text("Usaremos estos datos para estimar lo que cuesta recorrer cada kilómetro.")
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) { listOf("AUTO" to "Auto","MOTO" to "Moto").forEach { (id,label) -> FilterChip(draft.vehicleType==id,{ change(draft.copy(vehicleType=id)) },label={Text(label)}) } }
                Country.entries.forEach { c -> FilterChip(draft.country==c,{ change(draft.copy(country=c,enabled=(if(c==Country.CL) draft.enabled-Platform.DIDI else draft.enabled).ifEmpty {setOf(Platform.UBER)})) },label={Text("${if(c==Country.MX) "México" else "Chile"} · ${c.currency}")}) }
                Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    Energy.entries.forEach { e -> FilterChip(draft.energy==e,{ change(draft.copy(energy=e)) },label={Text(when(e){Energy.GASOLINE->"Gasolina";Energy.PREMIUM->"Premium";Energy.DIESEL->"Diésel";Energy.GAS->"Gas";Energy.ELECTRIC->"Eléctrico"})}) }
                }
                val unit=if(draft.energy==Energy.ELECTRIC) "kWh" else "litro"
                PlanNumber(invalid,"¿Cuántos kilómetros recorres con un $unit?",BigDecimal.valueOf(draft.efficiency)) { change(draft.copy(efficiency=it.toDouble())) }
                PlanNumber(invalid,"¿Cuánto cuesta un $unit? (${draft.country.currency})",draft.energyPrice) { change(draft.copy(energyPrice=it)) }
            }
            1 -> {
                Text("Incluye solo los gastos que pagas. El mantenimiento puede ser cero.")
                PlanNumber(invalid,"Mantenimiento (${draft.country.currency}/km)",draft.maintenancePerKm) { change(draft.copy(maintenancePerKm=it)) }
                OutlinedTextField(servicePrice,{servicePrice=it},label={Text("Costo de un servicio")},modifier=Modifier.fillMaxWidth(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal))
                OutlinedTextField(serviceKm,{serviceKm=it},label={Text("Kilómetros entre servicios")},modifier=Modifier.fillMaxWidth(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal))
                TextButton({ attempt { change(draft.copy(maintenancePerKm=FinancialPlanning.maintenance(parsePlan(servicePrice),parsePlan(serviceKm)))) } }) { Text("Calcular mantenimiento por km") }
                PlanNumber(invalid,"Otros gastos variables (${draft.country.currency}/km)",draft.planning.otherPerKm) { change(draft.copy(planning=draft.planning.copy(otherPerKm=it))) }
                PlanNumber(invalid,"Gastos fijos de un día (${draft.country.currency})",draft.planning.fixedDaily) { change(draft.copy(planning=draft.planning.copy(fixedDaily=it))) }
                Text("Los gastos fijos son un supuesto de la planificación; no se registran automáticamente como gastos pagados.",style=MaterialTheme.typography.bodySmall)
                draft.enabled.forEach { platform ->
                    PlanNumber(invalid,"${platform.label}: comisión (%)",(draft.commissions[platform] ?: BigDecimal.ZERO)*BigDecimal(100)) { change(draft.copy(commissions=draft.commissions+(platform to it.divide(BigDecimal(100))))) }
                    Row { Checkbox(draft.fareBases[platform]==FareBasis.DRIVER_PAYMENT,{ yes -> change(draft.copy(fareBases=draft.fareBases+(platform to if(yes) FareBasis.DRIVER_PAYMENT else FareBasis.GROSS_BEFORE_COMMISSION))) }); Text("La tarifa de ${platform.label} ya descuenta comisión",Modifier.padding(top=12.dp)) }
                }
            }
            2 -> {
                PlanNumber(invalid,"¿Cuánto quieres ganar libre al día? (${draft.country.currency})",draft.dailyGoal) { change(draft.copy(dailyGoal=it)) }
                Text("Dinero que quieres conservar después de cubrir los gastos estimados.",style=MaterialTheme.typography.bodySmall)
                PlanNumber(invalid,"¿Cuántas horas quieres trabajar al día?",draft.planning.hours) { change(draft.copy(planning=draft.planning.copy(hours=it))) }
                Text("No necesitas estimar los kilómetros de tu jornada. Los recorridos de cada oferta se analizan cuando aparecen.",style=MaterialTheme.typography.bodySmall)
            }
            3 -> {
                Text("Tú decides los límites. Tus costos y tu meta por hora sirven como orientación; no garantizan ganancias.")
                PlanNumber(invalid,"Verde por kilómetro",draft.greenKm) { change(draft.copy(greenKm=it)) }
                PlanNumber(invalid,"Verde por hora (Uber/DiDi)",draft.greenHour) { change(draft.copy(greenHour=it)) }
                PlanNumber(invalid,"Amarillo por kilómetro",draft.yellowKm) { change(draft.copy(yellowKm=it)) }
                PlanNumber(invalid,"Amarillo por hora (Uber/DiDi)",draft.yellowHour) { change(draft.copy(yellowHour=it)) }
                Text("Rojo: menos de ${draft.yellowKm.money(draft.country)} por km o ${draft.yellowHour.money(draft.country)} por hora. Verde también respeta tu recogida máxima. inDrive se evalúa solo por km si no muestra duración.")
                Row(Modifier.horizontalScroll(rememberScrollState())) { draft.enabled.forEach { p -> FilterChip(selected==p.name,{selected=p.name},label={Text(p.label)}) } }
                Text("Tipo de servicio para comparar referencias")
                Row(Modifier.horizontalScroll(rememberScrollState())) {FilterChip(selectedRegion.isEmpty(),{selectedRegion="";guidance=null},label={Text("Nacional")});regions.filter {it.country==draft.country}.forEach {region->FilterChip(selectedRegion==region.id,{selectedRegion=region.id;guidance=null},label={Text(region.name)})}}
                Row(Modifier.horizontalScroll(rememberScrollState())) {listOf(ServiceType.UNKNOWN to "Sin especificar",ServiceType.RIDE to "Pasajeros",ServiceType.DELIVERY to "Reparto").forEach {(service,label)->FilterChip(selectedService==service.name,{selectedService=service.name;guidance=null},label={Text(label)})}}
                ActionButton({ attempt {
                    guidance=FinancialPlanning.costGuidance(draft)
                    vm.loadMarket(Platform.valueOf(selected),region=selectedRegion.takeIf {id->regions.any {it.id==id && it.country==draft.country}},service=ServiceType.valueOf(selectedService),draft=draft)
                } }) { Text("Consultar mis costos y referencias") }
                guidance?.let { g ->
                    Card { Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                        Text("Tus costos y tu meta",style=MaterialTheme.typography.titleMedium)
                        Text("Energía: ${g.energyPerKm.money(draft.country)} ${draft.country.currency}/km")
                        Text("Costo variable: ${g.operatingPerKm.money(draft.country)} ${draft.country.currency}/km. Incluye energía, mantenimiento y otros gastos variables.")
                        Text("Gastos fijos: ${draft.planning.fixedDaily.money(draft.country)} ${draft.country.currency}/día")
                        Text("Meta neta: ${g.netGoalPerHour.money(draft.country)} ${draft.country.currency}/hora")
                        Text("La meta por hora es lo que quieres conservar. El pago de las ofertas debe cubrir además tus gastos y la comisión que corresponda. No es una tarifa recomendada ni una estimación de ingresos.",style=MaterialTheme.typography.bodySmall)
                        Text("Ajusta tus semáforos con los mínimos que buscas. Los costos totales dependen de los kilómetros que realmente recorras.",style=MaterialTheme.typography.bodySmall)
                        listOf(MarketMetric.OFFER_PER_KM to draft.greenKm,MarketMetric.OFFER_PER_HOUR to draft.greenHour).forEach {(metric,required)->
                            val comparable=market[metric]?.takeIf {it.filter.platform.name==selected && it.filter.country==draft.country && it.filter.serviceType.name==selectedService && it.filter.regionId==selectedRegion.takeIf {id->regions.any {it.id==id && it.country==draft.country}} && it.filter.fareBasis==(draft.fareBases[Platform.valueOf(selected)] ?: FareBasis.UNKNOWN)}
                            val warning=comparable?.let {MarketRecommendations.warning(required,it)}
                            val unit=if(metric==MarketMetric.OFFER_PER_KM)"km" else "hora de oferta"
                            if(warning!=null) Text("${warning.message}\nTu mínimo: ${warning.required.money(draft.country)}/$unit; referencia ${warning.reference.money(draft.country)}/$unit; diferencia ${warning.percentAbove.setScale(1,java.math.RoundingMode.HALF_UP)}%. Fuente: ${comparable.source}. Confianza: ${comparable.confidence}.")
                            else if(comparable?.availability!=Availability.AVAILABLE) Text("Todavía no hay una referencia comparable y confiable por $unit.",style=MaterialTheme.typography.bodySmall)
                        }
                    } }
                }
                TextButton({ change(config); guidance=null }) { Text("Recuperar mis valores guardados") }
                TextButton({scope.launch {vm.prefs.previousConfig.first()?.let(::change) ?: run {error="Todavía no hay una configuración anterior"}}}) {Text("Recuperar la configuración anterior")}
                ActionButton({ attempt { draft.validate(); confirm=true } },modifier=Modifier.fillMaxWidth().testTag("save_guided_config")) { Text("Revisar y guardar configuración") }
            }
        }
        error?.let { Text(it,color=MaterialTheme.colorScheme.error) }
        Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            if(step>0) OutlinedButton({step--;error=null}) {Text("Anterior")}
            if(step<3) ActionButton({ attempt {
                when(step) { 0 -> require(draft.efficiency.isFinite() && draft.efficiency>0 && draft.energyPrice>BigDecimal.ZERO) { "Completa rendimiento y precio mayores que cero" };1 -> require(draft.maintenancePerKm>=BigDecimal.ZERO && draft.planning.otherPerKm>=BigDecimal.ZERO && draft.planning.fixedDaily>=BigDecimal.ZERO) { "Los gastos no pueden ser negativos" } }
                step++
            } }) {Text("Siguiente")}
        }
        PrivacyPolicyLink(vm)
    }
    if(confirm) AlertDialog(onDismissRequest={confirm=false},title={Text("¿Aplicar estos valores?")},text={Text("Se guardarán tus cambios y se detendrá el radar para usar la nueva configuración. Tu historial conserva sus cálculos originales.")},confirmButton={TextButton({ vm.saveConfig(draft) { confirm=false; guidance=null;touched=false } }) {Text("Guardar cambios")}},dismissButton={TextButton({confirm=false}) {Text("Seguir editando")}})
}
private fun parsePlan(raw:String) = raw.trim().replace(',','.').toBigDecimalOrNull() ?: throw IllegalArgumentException("Usa un número; por ejemplo 24.50")
@Composable private fun PlanNumber(invalid:MutableMap<String,Boolean>,label:String,value:BigDecimal,onChange:(BigDecimal)->Unit) {
    var raw by rememberSaveable(label,value.toPlainString()) {mutableStateOf(value.toPlainString())}
    val parsed=raw.trim().replace(',','.').toBigDecimalOrNull()
    DisposableEffect(label){onDispose{invalid.remove(label)}}
    LaunchedEffect(label,raw) {invalid[label]=parsed==null || parsed<BigDecimal.ZERO}
    OutlinedTextField(raw,{raw=it;val number=it.trim().replace(',','.').toBigDecimalOrNull();invalid[label]=number==null || number<BigDecimal.ZERO;number?.let(onChange)},label={Text(label)},modifier=Modifier.fillMaxWidth(),singleLine=true,
        isError=parsed==null || parsed<BigDecimal.ZERO,supportingText={if(parsed==null || parsed<BigDecimal.ZERO) Text("Escribe un número mayor o igual a cero")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal))
}
