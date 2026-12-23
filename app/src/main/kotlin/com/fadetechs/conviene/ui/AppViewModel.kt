package com.fadetechs.conviene.ui

import android.app.Application
import android.content.*
import android.provider.Settings
import android.os.SystemClock
import com.fadetechs.conviene.BuildConfig
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.fadetechs.conviene.billing.Subscriptions
import com.fadetechs.conviene.billing.AnalysisAccess
import com.fadetechs.conviene.billing.checkAnalysisAccess
import com.fadetechs.conviene.core.*
import com.fadetechs.conviene.data.*
import com.fadetechs.conviene.service.*
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

@HiltViewModel class AppViewModel @Inject constructor(application: Application, val prefs: Preferences, val repository: LedgerRepository,
    val radar: Radar, val subscriptions: Subscriptions, val accountSession:com.fadetechs.conviene.auth.AccountSession,
    val marketContribution:MarketContribution,private val marketClient:MarketClient,private val appUpdateClient:AppUpdateClient) : AndroidViewModel(application) {
    val availableUpdate = MutableStateFlow<AppRelease?>(null)
    private var updateJob: Job? = null
    private var lastUpdateAttempt: Long? = null
    private val dismissedUpdates = mutableSetOf<Int>()
    fun dismissUpdate() { availableUpdate.value?.let { dismissedUpdates += it.versionCode }; availableUpdate.value = null }
    fun checkAppUpdate() {
        if (!BuildConfig.DIRECT_DISTRIBUTION || updateJob?.isActive == true) return
        val now = SystemClock.elapsedRealtime()
        if (lastUpdateAttempt?.let { now - it < 30 * 60_000L } == true) return
        lastUpdateAttempt = now
        updateJob = viewModelScope.launch {
            try {
                appUpdateClient.latest()?.takeIf { it.newerThan(BuildConfig.VERSION_CODE) && it.versionCode !in dismissedUpdates }
                    ?.let { availableUpdate.value = it }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { /* An unavailable update service must not block paid access or login. */ }
        }
    }
    val config = prefs.config.stateIn(viewModelScope, SharingStarted.Eagerly, DriverConfig())
    val entitlement = prefs.entitlement.stateIn(viewModelScope, SharingStarted.Eagerly, Entitlement())
    val ledger = combine(repository.ledger,prefs.owner) {value,owner->if(value.owner==owner)value else Ledger(owner=owner)}.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Ledger())
    val parking = prefs.parking.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val screenReadingConsent = prefs.screenReadingConsent.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val error = MutableStateFlow<String?>(null)
    val editTripId = MutableStateFlow<String?>(null)
    val reviewRadarRequested = MutableStateFlow(false)
    val inboxRequested = MutableStateFlow(false)
    fun checkInterruptedRadar() {
        viewModelScope.launch {
            try {
                val owner=prefs.owner.first()
                if(owner!="legacy" && !radar.active.value && !radar.starting.value) {
                    RadarStopNotifications(getApplication()).recover(owner)?.let {radar.message.value=it}
                }
            } catch(error:CancellationException) {throw error}
            catch(_:Exception) {android.util.Log.w("ConvieneRadar","No se pudo comprobar la sesión anterior")}
        }
    }
    val marketResults=MutableStateFlow<Map<MarketMetric,AnalyticsResult>>(emptyMap())
    val marketMessage=MutableStateFlow("")
    val accessMessage=MutableStateFlow("")
    val premiumHistory=MutableStateFlow<PremiumHistory?>(null)
    val checkingAccess=MutableStateFlow(false)
    private val accessMutex=Mutex()
    private suspend fun syncAccountProfile(owner: String) = withContext(OwnerScope(owner)) {
        val country=prefs.accountCountry.first() ?: return@withContext
        marketClient.send<AccountCountry,AccountCountry>("PUT","/v1/account/profile",AccountCountry(country))
    }
    fun refreshAccountAccess() = viewModelScope.launch {
        if(prefs.account.first()==null)return@launch
        val owner=prefs.owner.first()
        updateAccountAccess(owner)
        try {
            val history=withContext(OwnerScope(owner)) { marketClient.get<PremiumHistory>("/v1/account/premium-history") }
            if(prefs.owner.first()==owner) premiumHistory.value=history
        } catch(e:CancellationException) {throw e}
        catch(_:Exception) {if(prefs.owner.first()==owner) premiumHistory.value=null}
        // Profile synchronization must not delay or prevent an access lookup.
        try {syncAccountProfile(owner)}
        catch(e:CancellationException) {throw e}
        catch(_:Exception) { /* Retry on the next account refresh. */ }
    }
    private suspend fun updateAccountAccess(owner: String): Boolean = accessMutex.withLock {
        try {
            withContext(OwnerScope(owner)) {
                require(prefs.owner.first()==owner) { "La cuenta cambió" }
                val value=marketClient.get<Entitlement>("/v1/account/access")
                prefs.saveManualAccess(value,owner)
                accessMessage.value=if(value.active) "Acceso de tu cuenta actualizado" else "Sin días de acceso adicionales en tu cuenta"
            }
            true
        } catch(e:CancellationException){throw e}
        catch(_:Exception){
            if(prefs.owner.first()==owner) accessMessage.value="No se pudo actualizar el acceso de tu cuenta; se conserva la última verificación vigente"
            false
        }
    }
    private suspend fun analysisAccess(owner: String): AnalysisAccess {
        val result=checkAnalysisAccess({prefs.entitlement.first()},{updateAccountAccess(owner)})
        require(prefs.owner.first()==owner) { "La cuenta cambió; vuelve a abrir la operación" }
        return result
    }
    fun prepareRadarStart(ready: () -> Unit, purchase: () -> Unit) {
        if(checkingAccess.value || radar.starting.value)return
        checkingAccess.value=true
        viewModelScope.launch {
            try {
                require(prefs.account.first()!=null) { "Inicia sesión en Conviene" }
                when(analysisAccess(prefs.owner.first())) {
                    AnalysisAccess.ACTIVE -> ready()
                    AnalysisAccess.INACTIVE -> purchase()
                    AnalysisAccess.UNAVAILABLE -> error.value="No se pudo comprobar el acceso de tu cuenta. Revisa tu conexión y vuelve a iniciar el radar."
                }
            } catch(e:CancellationException){throw e}
            catch(e:Exception){error.value=e.message ?: "No se pudo comprobar el acceso de tu cuenta"}
            finally {checkingAccess.value=false}
        }
    }
    fun loadRegions() = viewModelScope.launch {try {prefs.saveMarketRegions(marketClient.get("/v1/market/regions"));prefs.saveMarketPolicy(marketClient.get("/v1/market/policy"))}catch(e:CancellationException){throw e}catch(_:Exception){/* Cached catalog remains available offline. */}}
    fun loadMarket(platform:Platform,region:String?=null,service:ServiceType=ServiceType.UNKNOWN,draft:DriverConfig?=null) = viewModelScope.launch {
        val current=draft ?: prefs.config.first(); val owner=prefs.owner.first()
        val until=java.time.LocalDate.now(java.time.ZoneOffset.UTC).plusDays(1).atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
        val basis=current.fareBases[platform] ?: FareBasis.UNKNOWN
        if(basis==FareBasis.UNKNOWN) { marketMessage.value="Indica en Mis gastos si la tarifa ya descuenta comisión para consultar referencias comparables"; marketResults.value=emptyMap(); return@launch }
        val results=mutableMapOf<MarketMetric,AnalyticsResult>()
        for(metric in MarketMetric.entries) {
            val filter=AnalyticsFilter(current.country,platform,metric,until-prefs.marketPolicy.first().windowDays*86_400_000L,until,region,service,basis)
            val cacheKey="${current.country}_${platform}_${metric}_${region ?: "national"}_${service}_${basis}"
            try {
                val result=marketClient.send<AnalyticsFilter,AnalyticsResult>("POST","/v1/market/statistics",filter)
                if(prefs.owner.first()!=owner) return@launch
                prefs.cacheMarket(cacheKey,result); results[metric]=result
                marketMessage.value="Referencias actualizadas; no representan ingresos de jornada"
            } catch(e:CancellationException) { throw e }
            catch(_:Exception) {
                prefs.cachedMarket(cacheKey)?.let { cached -> results[metric]=if(cached.updatedAt==null || System.currentTimeMillis()-cached.updatedAt!!>86_400_000L) cached.copy(availability=Availability.STALE) else cached }
                marketMessage.value="Sin conexión con el mercado. Se conserva tu cálculo local y se indica la antigüedad de la caché disponible."
            }
        }
        if(prefs.owner.first()==owner) marketResults.value=results
    }
    init {viewModelScope.launch {combine(prefs.account,prefs.accountCountry) { account,country -> account to country }.collectLatest { (account,_) ->
        premiumHistory.value=null
        if(account!=null) {subscriptions.connect();refreshAccountAccess()}
    }}}
    fun action(paid: Boolean = true, block: suspend () -> Unit):Job {
        val owner=accountSession.account.value?.let(::accountOwner) ?: "legacy"
        return viewModelScope.launch(OwnerScope(owner)) {
        try {
            require(prefs.account.first()!=null) { "Inicia sesión en Conviene" }
            require(prefs.owner.first()==owner){"La cuenta cambió; vuelve a abrir la operación"}
            if (paid) require(analysisAccess(owner).also {
                check(it!=AnalysisAccess.UNAVAILABLE) { "No se pudo comprobar el acceso de tu cuenta. Revisa tu conexión y vuelve a intentarlo." }
            }==AnalysisAccess.ACTIVE) {
                if (BuildConfig.DIRECT_DISTRIBUTION) "Habla con tu distribuidor para comprar o renovar tu mensualidad. Después pulsa Actualizar acceso de mi cuenta en Premium."
                else "Activa una prueba o suscripción y verifica tu acceso"
            }
            require(prefs.owner.first()==owner){"La cuenta cambió; vuelve a abrir la operación"}
            block()
        } catch(e:CancellationException){throw e}
        catch (e: Exception) { error.value = e.message ?: "No se pudo completar la operación" }
        }
    }
    fun saveConfig(value: DriverConfig, initialSetup: Boolean = false, done: () -> Unit) = action(false) {
        radar.stop("Configuración actualizada; inicia nuevamente el detector")
        getApplication<Application>().stopService(Intent(getApplication(), RadarService::class.java))
        prefs.saveConfig(value,if(initialSetup) InitialSetupStage.PERMISSIONS else null); prefs.confirmAccountCountry(value.country); done()
    }
    fun startRadar(simulation: Boolean = false): Job? {
        if(!radar.beginStart()) return null
        var submitted = false
        return action(!simulation) {
            val context = getApplication<Application>()
            config.value.validate()
            require(Settings.canDrawOverlays(context)) { "Concede el permiso de mostrar sobre otras aplicaciones" }
            if (!simulation) {
                require(prefs.screenReadingConsent.first()) { "Antes de iniciar el radar, abre Accesibilidad en Inicio y acepta el aviso de lectura de pantalla" }
                require(accessibilityEnabled(context)) { "Activa el servicio de accesibilidad de Conviene" }
                require(radar.accessibilityConnected.value) { "El servicio de accesibilidad no está conectado; desactiva y vuelve a activar Conviene en Accesibilidad" }
            }
            context.startForegroundService(Intent(context, RadarService::class.java)
                .setAction(if (simulation) RadarService.ACTION_SIMULATE else RadarService.ACTION_START))
            submitted = true
        }.also { job -> job.invokeOnCompletion { cause ->
            if(!submitted) {
                radar.starting.value = false
                if(!radar.active.value) radar.message.value = if(cause is CancellationException) "Inicio del radar cancelado"
                    else error.value ?: "No se pudo iniciar el radar"
            }
        } }
    }
    fun toggleShift() = action {
        val shift = repository.toggleShift()
        if(shift.endedAt == null && !radar.active.value) startRadar()
    }
    fun stopRadar() { radar.stop(); getApplication<Application>().stopService(Intent(getApplication(), RadarService::class.java)) }
    /** Stop radar and capture immediately, then persist the withdrawal; a failed write is reported, services stay stopped. */
    fun revokeScreenReadingConsent() = withdrawScreenReading(viewModelScope,
        stopReaders = {
            val context = getApplication<Application>()
            radar.stop(WITHDRAWAL_STOPPED)
            context.stopService(Intent(context, CaptureService::class.java))
            context.stopService(Intent(context, RadarService::class.java))
        },
        persist = { prefs.setScreenReadingConsent(false) },
        report = { message -> radar.message.value = message; error.value = message })
}
