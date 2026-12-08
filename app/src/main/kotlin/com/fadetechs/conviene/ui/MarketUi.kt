package com.fadetechs.conviene.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fadetechs.conviene.core.*
import kotlinx.coroutines.launch

@Composable internal fun AccountSettings(vm:AppViewModel,statisticsOnly:Boolean=false,onBack:()->Unit) {
    val accountId by vm.prefs.account.collectAsStateWithLifecycle(initialValue=null)
    val config by vm.config.collectAsStateWithLifecycle()
    val appearance by vm.prefs.appearance.collectAsStateWithLifecycle(initialValue="SYSTEM")
    val consent by vm.prefs.marketConsent.collectAsStateWithLifecycle(initialValue=ContributionConsent(false,null))
    val pendingControl by vm.prefs.marketControl.collectAsStateWithLifecycle(initialValue=null)
    val regions by vm.prefs.marketRegions.collectAsStateWithLifecycle(initialValue=initialRegions)
    val policy by vm.prefs.marketPolicy.collectAsStateWithLifecycle(initialValue=MarketPolicy())
    LaunchedEffect(Unit){vm.loadRegions()}
    val scope=rememberCoroutineScope()
    var region by rememberSaveable { mutableStateOf(consent.regionId ?: initialRegions.first {it.country==config.country}.id) }
    LaunchedEffect(config.country,consent.regionId,regions) {
        region=regions.firstOrNull {it.id==consent.regionId && it.country==config.country}?.id
            ?: region.takeIf {id->regions.any {it.id==id && it.country==config.country}}
            ?: regions.firstOrNull {it.country==config.country}?.id.orEmpty()
    }
    var confirmation by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        TextButton(onBack) {Text(if(statisticsOnly) "Volver a permisos" else "Volver a configuración")}
        PageTitle(if(statisticsOnly) "Compartir estadísticas" else "Cuenta y estadísticas","TÚ DECIDES",AppColors.blue)
        if(!statisticsOnly) {
            Text("ID de tu cuenta",style=MaterialTheme.typography.titleMedium)
            androidx.compose.foundation.text.selection.SelectionContainer { Text(accountId.orEmpty(),style=MaterialTheme.typography.bodySmall) }
            Text("Apariencia",style=MaterialTheme.typography.titleLarge)
            Row(Modifier.horizontalScroll(rememberScrollState())) { listOf("SYSTEM" to "Sistema","LIGHT" to "Claro","DARK" to "Oscuro").forEach { (id,label) -> FilterChip(appearance==id,{scope.launch {vm.prefs.saveAppearance(id)}},label={Text(label)}) } }
        }
        Text("Compartir estadísticas",style=MaterialTheme.typography.titleLarge)
        Text("Opcional. Envía estadísticas al servidor de Conviene para elaborar referencias del mercado por ciudad. Puedes usar el radar y tus finanzas sin compartirlas y retirar tu consentimiento cuando quieras.")
        Text("Comparte solo tarifas, distancias, tiempos disponibles, plataforma, servicio y franja horaria de las ofertas. No se envían pasajeros, direcciones, capturas, GPS ni tus finanzas personales.")
        Text("Las aportaciones se vinculan de forma seudónima a tu cuenta; no son automáticamente anónimas. Ofertas: ${policy.rawDays} días. Resúmenes horarios: ${policy.hourlyDays} días, diarios: ${policy.dailyMonths} meses y mensuales: ${policy.monthlyYears} años. Al activar se verifica esta política con el servidor.",style=MaterialTheme.typography.bodySmall)
        Text("Ciudad seleccionada manualmente",style=MaterialTheme.typography.titleMedium)
        regions.filter {it.country==config.country}.forEach { r -> FilterChip(region==r.id,{region=r.id},label={Text(r.name)}) }
        Text(if(consent.enabled) "Contribución activa" else "Contribución desactivada")
        if(pendingControl!=null) Text("La contribución ya está detenida en este teléfono. Falta confirmar la solicitud con el servidor cuando vuelva la conexión.",color=MaterialTheme.colorScheme.error)
        ActionButton({confirmation=if(consent.enabled) "disable" else "enable"},enabled=!busy) {Text(if(consent.enabled) "Desactivar contribución" else "Revisar y aceptar contribución")}
        OutlinedButton({confirmation="delete"},enabled=!busy) {Text("Eliminar mis aportaciones del servidor")}
        Text("Eliminar aportaciones borra ofertas individuales todavía conservadas y reconstruye sus resúmenes recientes. Los resúmenes históricos ya consolidados pueden permanecer: no contienen ofertas individuales, pero no se afirma que sean automáticamente anónimos. Consulta las limitaciones en la política de privacidad.",style=MaterialTheme.typography.bodySmall)
        if(!statisticsOnly) OutlinedButton({confirmation="signout"},enabled=!busy) {Text("Cerrar sesión")}
    }
    confirmation?.let { action -> AlertDialog(onDismissRequest={if(!busy)confirmation=null},title={Text(when(action){"enable"->"¿Aportar estadísticas?";"disable"->"¿Detener la contribución?";"delete"->"¿Eliminar tus aportaciones?";else->"¿Cerrar sesión?"})},
        text={Text(when(action){"enable"->"Aceptas compartir los campos estadísticos descritos para la ciudad elegida. Puedes desactivarlo cuando quieras. Tus semáforos y tus finanzas no se modifican.";"disable"->"Se detendrán los nuevos envíos y se borrará la cola pendiente de este teléfono.";"delete"->"La eliminación afecta las aportaciones estadísticas del servidor, no tus viajes y gastos locales.";else->"Se detendrán el radar y la sincronización. Tus registros locales se conservarán para esta cuenta."})},
        confirmButton={TextButton({scope.launch {busy=true;try {when(action){"enable"->vm.marketContribution.setConsent(true,region);"disable"->vm.marketContribution.setConsent(false,region);"delete"->vm.marketContribution.deleteContributions();else->vm.accountSession.signOut()};confirmation=null}catch(e:Exception){vm.error.value=e.message;confirmation=null}finally{busy=false}}},enabled=!busy) {Text(if(action=="enable") "Aceptar y activar" else "Confirmar")}},
        dismissButton={TextButton({confirmation=null},enabled=!busy) {Text("Cancelar")}}) }
}
