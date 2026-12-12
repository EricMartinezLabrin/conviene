package com.fadetechs.conviene.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fadetechs.conviene.core.*
import com.fadetechs.conviene.data.codec
import com.fadetechs.conviene.data.InitialSetupStage
import com.fadetechs.conviene.data.OwnerScope
import androidx.activity.compose.BackHandler
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import java.math.BigDecimal

@Composable internal fun SettingsPage(vm: AppViewModel, config: DriverConfig) {
    var advanced by rememberSaveable {mutableStateOf(false)}
    var account by rememberSaveable {mutableStateOf(false)}
    if(account){AccountSettings(vm){account=false};return}
    Column {
        if(advanced) {
            TextButton({advanced=false},Modifier.padding(horizontal=16.dp)){Text("Volver a Reglas")}
            AdvancedSettingsPage(vm,config)
        } else RulesEditor(vm,config,{advanced=true},{account=true})
    }
}

@Composable private fun AccordionCard(title: String, summary: String, expanded: Boolean, toggle: () -> Unit, collapsible: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(24.dp),border=BorderStroke(1.dp,AppColors.line),colors=CardDefaults.cardColors(containerColor=AppColors.panel)) {
        Row(Modifier.fillMaxWidth().then(if(collapsible)Modifier.clickable(onClick=toggle)else Modifier).padding(16.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                Text(title,style=MaterialTheme.typography.titleMedium)
                Text(summary,style=MaterialTheme.typography.bodySmall,color=AppColors.muted)
            }
            if(collapsible) Icon(if(expanded)Icons.Default.ExpandLess else Icons.Default.ExpandMore,if(expanded)"Contraer $title" else "Expandir $title",tint=AppColors.muted)
        }
        AnimatedVisibility(expanded) {
            Column(Modifier.padding(start=16.dp,end=16.dp,bottom=16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                HorizontalDivider(color=AppColors.line)
                content()
            }
        }
    }
}

@Composable internal fun RulesEditor(vm: AppViewModel, config: DriverConfig, advanced: () -> Unit, account: () -> Unit,
    setupStage: InitialSetupStage? = null, setupOwner: String? = null, moveSetup: (InitialSetupStage, String?) -> Unit = { _, _ -> }) {
    var encoded by rememberSaveable {mutableStateOf(codec.encodeToString(config))}
    var touched by rememberSaveable {mutableStateOf(false)}
    val savedDraft by vm.prefs.wizardDraft.collectAsStateWithLifecycle(initialValue=null)
    val scope=rememberCoroutineScope()
    LaunchedEffect(config,savedDraft){if(!touched)encoded=savedDraft?:codec.encodeToString(config)}
    LaunchedEffect(encoded,touched){if(touched){kotlinx.coroutines.delay(400);if(setupOwner!=null)withContext(OwnerScope(setupOwner)){vm.prefs.saveWizardDraft(encoded)} else vm.prefs.saveWizardDraft(encoded)}}
    val draft=codec.decodeFromString<DriverConfig>(encoded)
    var signals by rememberSaveable {mutableStateOf(true)}
    var vehicle by rememberSaveable {mutableStateOf(false)}
    var costs by rememberSaveable {mutableStateOf(false)}
    var goal by rememberSaveable {mutableStateOf(false)}
    var error by remember {mutableStateOf<String?>(null)}
    var options by remember {mutableStateOf(false)}
    var confirm by remember {mutableStateOf(false)}
    var guidance by remember {mutableStateOf<CostGuidance?>(null)}
    var servicePrice by rememberSaveable {mutableStateOf("1500")}
    var serviceKm by rememberSaveable {mutableStateOf("10000")}
    var selected by rememberSaveable {mutableStateOf(config.enabled.first().name)}
    var selectedRegion by rememberSaveable {mutableStateOf("")}
    var selectedService by rememberSaveable {mutableStateOf(ServiceType.UNKNOWN.name)}
    val market by vm.marketResults.collectAsStateWithLifecycle()
    val regions by vm.prefs.marketRegions.collectAsStateWithLifecycle(initialValue=initialRegions)
    LaunchedEffect(Unit){vm.loadRegions()}
    LaunchedEffect(draft.enabled){if(draft.enabled.none {it.name==selected})selected=(draft.enabled.firstOrNull()?:Platform.UBER).name}
    val invalid=remember(setupStage) {mutableStateMapOf<String,Boolean>()}
    fun change(value: DriverConfig){touched=true;encoded=codec.encodeToString(value);error=null;guidance=null}
    fun attempt(block: () -> Unit){try{require(invalid.values.none {it}){"Corrige los campos marcados antes de continuar"};block();error=null}catch(e:IllegalArgumentException){error=e.message?:"Revisa los valores"}}
    fun review(){attempt {draft.validate();confirm=true}}
    fun backSetup(){setupStage?.let {moveSetup(InitialSetupStage.entries[it.ordinal-1],encoded)}}
    if(setupStage!=null) BackHandler {backSetup()}
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        if(setupStage==null) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text("Vehículo y reglas",Modifier.weight(1f),style=MaterialTheme.typography.headlineSmall)
            Box {
                IconButton({options=true}){Icon(Icons.Default.MoreVert,"Opciones de reglas")}
                DropdownMenu(expanded=options,onDismissRequest={options=false}) {
                    DropdownMenuItem(text={Text("Ajustes avanzados")},onClick={options=false;advanced()})
                    DropdownMenuItem(text={Text("Cuenta y estadísticas")},onClick={options=false;account()})
                }
            }
            Button({review()},Modifier.testTag("save_guided_config"),shape=RoundedCornerShape(12.dp)){Text("Guardar")}
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            OutlinedButton(account,Modifier.weight(1f)){Text("Mi cuenta")}
            SignOutButton(vm,Modifier.weight(1f))
        }
        } else {
            PageTitle(when(setupStage){InitialSetupStage.VEHICLE->"Tu vehículo";InitialSetupStage.COSTS->"Costos y plataformas";InitialSetupStage.GOAL->"Tu meta diaria";else->"Tus semáforos"},"CONFIGURACIÓN INICIAL",AppColors.green)
            Text("Usa tus valores reales. Podrás cambiarlos después en Reglas.",style=MaterialTheme.typography.bodySmall,color=AppColors.muted)
        }
        if(touched)StatePill("Cambios sin guardar",AppColors.orange)
        error?.let {Text(it,color=AppColors.red,style=MaterialTheme.typography.bodySmall)}
        if(setupStage==null || setupStage==InitialSetupStage.SIGNALS) AccordionCard("Mis Semáforos","Verde ${displayAmount(draft.greenKm,draft.country)}/km · Ámbar ${displayAmount(draft.yellowKm,draft.country)}/km",signals||setupStage!=null,{signals=!signals},setupStage==null) {
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                Surface(Modifier.weight(1f),shape=RoundedCornerShape(16.dp),color=AppColors.green.copy(alpha=.08f),border=BorderStroke(1.dp,AppColors.green.copy(alpha=.25f))) {
                    Column(Modifier.padding(10.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                        Text("Verde · Ideal",color=AppColors.green,style=MaterialTheme.typography.titleSmall)
                        PlanNumber(invalid,"Verde /km",draft.greenKm){change(draft.copy(greenKm=it))}
                        PlanNumber(invalid,"Verde /hora",draft.greenHour){change(draft.copy(greenHour=it))}
                    }
                }
                Surface(Modifier.weight(1f),shape=RoundedCornerShape(16.dp),color=AppColors.orange.copy(alpha=.08f),border=BorderStroke(1.dp,AppColors.orange.copy(alpha=.25f))) {
                    Column(Modifier.padding(10.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                        Text("Ámbar · Aceptable",color=AppColors.orange,style=MaterialTheme.typography.titleSmall)
                        PlanNumber(invalid,"Ámbar /km",draft.yellowKm){change(draft.copy(yellowKm=it))}
                        PlanNumber(invalid,"Ámbar /hora",draft.yellowHour){change(draft.copy(yellowHour=it))}
                    }
                }
            }
            StatePill("Rojo: por debajo del ámbar",AppColors.red)
            Text("Pago ofrecido · inDrive sin duración: solo /km",style=MaterialTheme.typography.bodySmall,color=AppColors.muted)
        }
        if(setupStage==null || setupStage==InitialSetupStage.VEHICLE) AccordionCard("Vehículo y Combustible","${if(draft.vehicleType=="MOTO")"Moto" else "Auto"} · ${draft.efficiency} ${if(draft.energy==Energy.ELECTRIC)"km/kWh" else "km/L"} · ${draft.country.currency}",vehicle||setupStage!=null,{vehicle=!vehicle},setupStage==null) {
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){listOf("AUTO" to "Auto","MOTO" to "Moto").forEach {(id,label)->FilterChip(draft.vehicleType==id,{change(draft.copy(vehicleType=id))},label={Text(label)})}}
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){Country.entries.forEach {c->FilterChip(draft.country==c,{change(draft.copy(country=c,enabled=(if(c==Country.CL)draft.enabled-Platform.DIDI else draft.enabled).ifEmpty {setOf(Platform.UBER)}))},label={Text("${if(c==Country.MX)"México" else "Chile"} · ${c.currency}")})}}
            Row(Modifier.horizontalScroll(rememberScrollState())){Energy.entries.forEach {e->FilterChip(draft.energy==e,{change(draft.copy(energy=e))},label={Text(when(e){Energy.GASOLINE->"Gasolina";Energy.PREMIUM->"Premium";Energy.DIESEL->"Diésel";Energy.GAS->"Gas";Energy.ELECTRIC->"Eléctrico"})})}}
            PlanNumber(invalid,"Rendimiento (${if(draft.energy==Energy.ELECTRIC)"km/kWh" else "km/L"})",BigDecimal.valueOf(draft.efficiency)){change(draft.copy(efficiency=it.toDouble()))}
            PlanNumber(invalid,"Precio energía (${draft.country.currency}/${if(draft.energy==Energy.ELECTRIC)"kWh" else "L"})",draft.energyPrice){change(draft.copy(energyPrice=it))}
        }
        if(setupStage==null || setupStage==InitialSetupStage.COSTS) AccordionCard("Mantenimiento y Comisiones","${displayAmount(draft.maintenancePerKm,draft.country)}/km · Fijos ${displayAmount(draft.planning.fixedDaily,draft.country)}/día",costs||setupStage!=null,{costs=!costs},setupStage==null) {
            PlanNumber(invalid,"Mantenimiento /km",draft.maintenancePerKm){change(draft.copy(maintenancePerKm=it))}
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(servicePrice,{servicePrice=it},label={Text("Servicio ($)")},modifier=Modifier.weight(1f),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal))
                OutlinedTextField(serviceKm,{serviceKm=it},label={Text("Cada (km)")},modifier=Modifier.weight(1f),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal))
            }
            TextButton({attempt{change(draft.copy(maintenancePerKm=FinancialPlanning.maintenance(parsePlan(servicePrice),parsePlan(serviceKm))))}}){Text("Calcular mantenimiento por km")}
            PlanNumber(invalid,"Otros variables /km",draft.planning.otherPerKm){change(draft.copy(planning=draft.planning.copy(otherPerKm=it)))}
            PlanNumber(invalid,"Gastos fijos diarios",draft.planning.fixedDaily){change(draft.copy(planning=draft.planning.copy(fixedDaily=it)))}
            Platform.entries.filter {draft.country!=Country.CL||it!=Platform.DIDI}.forEach {p->
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    Checkbox(p in draft.enabled,{checked->change(draft.copy(enabled=if(checked)draft.enabled+p else draft.enabled-p))})
                    Box(Modifier.weight(1f)){PlanNumber(invalid,"${p.label} (%)",(draft.commissions[p]?:BigDecimal.ZERO)*BigDecimal(100)){change(draft.copy(commissions=draft.commissions+(p to it.divide(BigDecimal(100)))))}}
                    Column(horizontalAlignment=Alignment.CenterHorizontally){Checkbox(draft.fareBases[p]==FareBasis.DRIVER_PAYMENT,{net->change(draft.copy(fareBases=draft.fareBases+(p to if(net)FareBasis.DRIVER_PAYMENT else FareBasis.GROSS_BEFORE_COMMISSION)))});Text("Ya neta",style=MaterialTheme.typography.labelSmall)}
                }
                if(setupStage!=null && p in draft.enabled) {
                    Text("¿Qué importe muestra ${p.label}?",style=MaterialTheme.typography.bodySmall)
                    Column {
                        listOf(FareBasis.DRIVER_PAYMENT to "Pago al conductor",FareBasis.GROSS_BEFORE_COMMISSION to "Antes de comisión").forEach {(basis,label)->
                            FilterChip(draft.fareBases[p]==basis,{change(draft.copy(fareBases=draft.fareBases+(p to basis)))},label={Text(label)},modifier=Modifier.testTag("setup_basis_${p.name}_${basis.name}"))
                        }
                    }
                }
            }
            if(setupStage==null) {
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){draft.enabled.forEach {p->FilterChip(selected==p.name,{selected=p.name;guidance=null},label={Text(p.label)})}}
            TextButton({attempt {guidance=FinancialPlanning.costGuidance(draft);vm.loadMarket(Platform.valueOf(selected),selectedRegion.takeIf {id->regions.any {it.id==id&&it.country==draft.country}},ServiceType.valueOf(selectedService),draft)}}){Text("Consultar mis costos y referencias")}
            guidance?.let {g->
                StatePill("Costo variable ${displayAmount(g.operatingPerKm,draft.country)}/km",AppColors.orange)
                Text("Meta neta: ${g.netGoalPerHour.money(draft.country)} ${draft.country.currency}/hora",style=MaterialTheme.typography.bodySmall)
                Text("Energía ${displayAmount(g.energyPerKm,draft.country)}/km · Fijos ${displayAmount(draft.planning.fixedDaily,draft.country)}/día",style=MaterialTheme.typography.bodySmall,color=AppColors.muted)
                Text("Meta libre; los cobros deben cubrir además costos y comisión.",style=MaterialTheme.typography.bodySmall,color=AppColors.muted)
                Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    FilterChip(selectedRegion.isEmpty(),{selectedRegion=""},label={Text("Nacional")})
                    regions.filter {it.country==draft.country}.forEach {r->FilterChip(selectedRegion==r.id,{selectedRegion=r.id},label={Text(r.name)})}
                }
                Row(Modifier.horizontalScroll(rememberScrollState())){listOf(ServiceType.UNKNOWN to "Sin especificar",ServiceType.RIDE to "Pasajeros",ServiceType.DELIVERY to "Reparto").forEach {(v,label)->FilterChip(selectedService==v.name,{selectedService=v.name},label={Text(label)})}}
                listOf(MarketMetric.OFFER_PER_KM to draft.greenKm,MarketMetric.OFFER_PER_HOUR to draft.greenHour).forEach {(metric,required)->
                    val comparable=market[metric]?.takeIf {it.filter.platform.name==selected&&it.filter.country==draft.country&&it.filter.serviceType.name==selectedService&&it.filter.regionId==selectedRegion.takeIf {id->regions.any {it.id==id&&it.country==draft.country}}&&it.filter.fareBasis==(draft.fareBases[Platform.valueOf(selected)]?:FareBasis.UNKNOWN)}
                    val warning=comparable?.let {MarketRecommendations.warning(required,it)}
                    if(warning!=null)Text("${warning.message} · Referencia ${displayAmount(warning.reference,draft.country)}",style=MaterialTheme.typography.bodySmall,color=AppColors.orange)
                    else if(comparable?.availability!=Availability.AVAILABLE)Text("Sin referencia comparable por ${if(metric==MarketMetric.OFFER_PER_KM)"km" else "hora"}",style=MaterialTheme.typography.bodySmall,color=AppColors.muted)
                }
            }
            }
        }
        if(setupStage==null || setupStage==InitialSetupStage.GOAL) AccordionCard("Meta Diaria","${displayAmount(draft.dailyGoal,draft.country)} libres · ${draft.planning.hours} h",goal||setupStage!=null,{goal=!goal},setupStage==null) {
            PlanNumber(invalid,"Ganancia libre diaria (${draft.country.currency})",draft.dailyGoal){change(draft.copy(dailyGoal=it))}
            PlanNumber(invalid,"Horas diarias",draft.planning.hours){change(draft.copy(planning=draft.planning.copy(hours=it)))}
            PlanNumber(invalid,"Km diarios (opcional)",draft.planning.kilometres){change(draft.copy(planning=draft.planning.copy(kilometres=it)))}
        }
        if(setupStage==null) Row(Modifier.horizontalScroll(rememberScrollState())) {
            TextButton({change(config);invalid.clear()}){Text("Recuperar mis valores guardados")}
            TextButton({scope.launch{vm.prefs.previousConfig.first()?.let {change(it);invalid.clear()}?:run{error="Todavía no hay una configuración anterior"}}}){Text("Configuración anterior")}
        }
        if(setupStage!=null) Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            OutlinedButton({backSetup()},Modifier.weight(1f).testTag("setup_back")){Text("Atrás")}
            OutlinedButton({attempt {
                when(setupStage) {
                    InitialSetupStage.VEHICLE -> require(draft.efficiency.isFinite() && draft.efficiency>0 && draft.energyPrice>BigDecimal.ZERO){"Completa el rendimiento y el precio de energía con valores mayores que cero"}
                    InitialSetupStage.COSTS -> {
                        require(draft.enabled.isNotEmpty()){ "Selecciona al menos una plataforma" }
                        require(draft.commissions.values.all {it>=BigDecimal.ZERO && it<BigDecimal.ONE}){"Las comisiones deben estar entre 0 y menos de 100%"}
                        require(draft.enabled.all {draft.fareBases[it] in setOf(FareBasis.DRIVER_PAYMENT,FareBasis.GROSS_BEFORE_COMMISSION)}){"Indica qué importe muestra cada plataforma seleccionada"}
                    }
                    InitialSetupStage.GOAL -> FinancialPlanning.costGuidance(draft)
                    InitialSetupStage.SIGNALS -> {draft.validate();confirm=true;return@attempt}
                    else -> Unit
                }
                moveSetup(InitialSetupStage.entries[setupStage.ordinal+1],encoded)
            }},Modifier.weight(1f).testTag("setup_next")){Text(if(setupStage==InitialSetupStage.SIGNALS)"Revisar y guardar" else "Continuar")}
        }
        PrivacyPolicyLink(vm)
    }
    if(confirm)AlertDialog(onDismissRequest={confirm=false},title={Text("¿Aplicar estos valores?")},text={Text("Se guardarán tus reglas y se detendrá el radar. Tu historial conserva sus cálculos.")},confirmButton={TextButton({vm.saveConfig(draft){confirm=false;guidance=null;touched=false;if(setupStage!=null)moveSetup(InitialSetupStage.PERMISSIONS,null)}}){Text("Guardar cambios")}},dismissButton={TextButton({confirm=false}){Text("Seguir editando")}})
}
private fun parsePlan(raw: String)=raw.trim().replace(',','.').toBigDecimalOrNull()?:throw IllegalArgumentException("Usa un número; por ejemplo 24.50")
@Composable private fun PlanNumber(invalid: MutableMap<String,Boolean>, label: String, value: BigDecimal, onChange: (BigDecimal) -> Unit) {
    val fieldKey=label.substringBefore('(').trim()
    var raw by rememberSaveable(fieldKey,value.toPlainString()){mutableStateOf(value.toPlainString())}
    val parsed=raw.trim().replace(',','.').toBigDecimalOrNull()
    LaunchedEffect(fieldKey,raw){invalid[fieldKey]=parsed==null||parsed<BigDecimal.ZERO}
    OutlinedTextField(raw,{raw=it;val number=it.trim().replace(',','.').toBigDecimalOrNull();invalid[fieldKey]=number==null||number<BigDecimal.ZERO;number?.let(onChange)},label={Text(label)},modifier=Modifier.fillMaxWidth(),singleLine=true,shape=RoundedCornerShape(12.dp),
        isError=parsed==null||parsed<BigDecimal.ZERO,colors=OutlinedTextFieldDefaults.colors(unfocusedContainerColor=AppColors.surface,focusedContainerColor=AppColors.surface),supportingText=if(parsed==null||parsed<BigDecimal.ZERO){{Text("Número ≥ 0")}}else null,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal))
}
