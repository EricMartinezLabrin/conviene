package com.fadetechs.conviene.service

import android.app.*
import android.content.*
import android.os.*
import android.provider.Settings
import androidx.core.app.NotificationCompat
import com.fadetechs.conviene.BuildConfig
import com.fadetechs.conviene.MainActivity
import com.fadetechs.conviene.R
import com.fadetechs.conviene.core.*
import com.fadetechs.conviene.data.*
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

data class OverlaySafety(val controls: List<ScreenBounds>, val cards: List<ScreenBounds>, val observedAt: Long, val revision: Long)

@Singleton class Radar @Inject constructor(private val prefs: Preferences, private val ledger: LedgerRepository) {
    val active = MutableStateFlow(false)
    val starting = MutableStateFlow(false)
    val evaluations = MutableStateFlow<List<ScreenEvaluation>>(emptyList())
    val message = MutableStateFlow("Detector detenido")
    val foregroundPackage = MutableStateFlow<String?>(null)
    val capturing = MutableStateFlow(false)
    val nativeCaptureAvailable = MutableStateFlow(false)
    val accessibilityConnected = MutableStateFlow(false)
    // The owning foreground service receives stops synchronously, before its coroutine scope is destroyed.
    internal var stopObserver: ((String, Boolean) -> Unit)? = null
    val ocrStatus = MutableStateFlow("OCR sin iniciar")
    internal val notificationTitle = combine(active, starting, evaluations) { enabled, pending, values ->
        when {
            pending -> "Conviene: iniciando"
            enabled -> "Conviene: detector activo"
            values.any { it.evaluation.offer.simulated } -> "Conviene: simulación"
            else -> null
        }
    }.distinctUntilChanged()
    fun beginStart(): Boolean = starting.compareAndSet(false, true).also { accepted ->
        if(accepted) message.value = "Iniciando radar…"
    }
    val overlayBounds = MutableStateFlow<List<ScreenBounds>>(emptyList())
    val overlaySafety = MutableStateFlow<OverlaySafety?>(null)
    var overlayStableUntil = 0L
        internal set
    private val tracker = ScreenOfferTracker()
    private val acceptanceTracker = OfferAcceptanceTracker()
    private val dismissed = mutableMapOf<String, String>()
    var screenRevision = 0L
        private set
    private val parser = OfferParser()
    private val processing = Mutex()
    private var lastValidAt = 0L
    private var lastCompleteAccessibilityAt = 0L
    private var lastOcrAt = 0L
    suspend fun permitsScreenReading(platform: Platform? = null) = active.value && prefs.account.first()!=null && prefs.screenReadingConsent.first() &&
        (platform == null || platform in prefs.config.first().enabled)
    suspend fun process(platform: Platform, nodes: List<ScreenText>, fromOcr: Boolean = false, revision: Long = screenRevision) = processing.withLock {
        if (!permitsScreenReading(platform) || revision != screenRevision) return@withLock
        val readingOwner = prefs.owner.first()
        val config = prefs.config.first()
        if (platform !in config.enabled) { message.value = "${platform.label}: plataforma deshabilitada en Ajustes"; return@withLock }
        if (!prefs.entitlement.first().permitsAnalysis(System.currentTimeMillis())) return@withLock
        val rideScreen = if(platform == Platform.DIDI) DidiTripLifecycle.read(nodes, config.country) else null
        if(rideScreen != null) {
            try {
                if(rideScreen.stage in setOf(DidiTripStage.PICKUP, DidiTripStage.WAITING, DidiTripStage.PIN)) {
                    acceptanceTracker.captureAssignedDidiRide(SystemClock.elapsedRealtime())?.let { recordAcceptance(it) }
                }
                clearVisibleOffers()
                if(prefs.owner.first() != readingOwner || !permitsScreenReading(platform) || !prefs.entitlement.first().permitsAnalysis(System.currentTimeMillis())) return@withLock
                val trip = withContext(OwnerScope(readingOwner)) { ledger.observeDidiTrip(rideScreen) }
                message.value = when {
                    trip?.awaitingIncome == true -> "DiDi: viaje terminado; ingreso por confirmar en Finanzas"
                    trip?.status == TripStatus.COMPLETED -> "DiDi: viaje completado; ingreso final registrado"
                    trip == null -> "DiDi: no hay un viaje automático único para vincular; revisa Finanzas"
                    rideScreen.stage == DidiTripStage.RATING -> "DiDi: falta confirmar el ingreso final; revisa Finanzas"
                    else -> "DiDi: viaje detectado; registro automático activo"
                }
            } catch(e: CancellationException) { throw e }
            catch(_: Exception) {
                if(prefs.owner.first() == readingOwner) message.value = "No se pudo actualizar el viaje detectado; revisa Finanzas"
            }
            return@withLock
        }
        val detected = parser.parseOffers(platform, config.country, nodes)
        val now = SystemClock.elapsedRealtime()
        // Refresh geometry even when the offer price/verdict has not changed or OCR is redundant.
        overlaySafety.value = OverlaySafety(rejectionControlBounds(nodes), detected.mapNotNull { it.cardBounds }, now, revision)
        if(platform == Platform.UBER && detected.isEmpty() && parser.isUberIdleScreen(nodes)) {
            // A confirmed return to the idle map supersedes the display hold and in-flight offer OCR.
            screenChanged(); tracker.clear(); evaluations.value = emptyList(); lastValidAt = 0L
            acceptanceTracker.clear()
            message.value = "Uber: esperando una solicitud de viaje visible"
            return@withLock
        }
        if(fromOcr && now - lastCompleteAccessibilityAt < 2000 && detected.isNotEmpty() && detected.all { item -> evaluations.value.any { it.evaluation.offer.signature == item.offer.signature && it.cardBounds == item.cardBounds } }) return@withLock
        val unavailableVisible = parser.hasUnavailableOffer(nodes)
        if(unavailableVisible && detected.isEmpty()) {
            clearVisibleOffers(); acceptanceTracker.clear(); tracker.clear()
            message.value = "${platform.label}: oferta retirada"
            return@withLock
        }
        if(!fromOcr && !unavailableVisible && (now - lastOcrAt < 1500 || now < overlayStableUntil) &&
            (detected.size < evaluations.value.size || detected.any {
                it.offer.totalKm == null || (it.offer.platform != Platform.INDRIVE && it.offer.totalMinutes == null) ||
                    (it.offer.platform == Platform.INDRIVE &&
                        ((config.inDrivePayments != PaymentMethod.known && it.offer.paymentMethod == PaymentMethod.UNKNOWN) ||
                            (config.inDriveServices != ServiceType.known && it.offer.serviceType == ServiceType.UNKNOWN)))
            })) return@withLock
        if (detected.isEmpty()) {
            message.value = if(fromOcr) "${platform.label}: OCR activo, sin oferta reconocible en esta captura"
                else "${platform.label}: ${if(nodes.isEmpty()) "sin texto accesible" else "sin oferta reconocible"}. ${if(nativeCaptureAvailable.value) "Lectura visual automática disponible" else if(capturing.value) "OCR autorizado como alternativa" else "Autoriza una sesión OCR en Inicio si hay una oferta visible"}"
            if(evaluations.value.any { it.cardBounds != null }) evaluations.value = emptyList()
            if (now - lastValidAt > 1800) { tracker.clear(); evaluations.value = emptyList() }
            return@withLock
        }
        val tracked = tracker.update(detected)
        val results = tracked.map { ScreenEvaluation(Profitability.evaluate(it.offer, config), it.cardBounds) }
        if(prefs.owner.first() != readingOwner || !active.value || revision != screenRevision) return@withLock
        acceptanceTracker.observe(readingOwner, results.filterNot { dismissed[it.evaluation.offer.id] == it.evaluation.offer.signature }, now)
        if(!fromOcr && results.all { it.evaluation.level != Level.UNKNOWN }) lastCompleteAccessibilityAt = now
        if(fromOcr) lastOcrAt = now
        lastValidAt = now
        message.value = "${platform.label}: ${if(fromOcr) "OCR" else "accesibilidad"} · ${results.size} oferta(s) analizada(s)${if(results.any { it.evaluation.level == Level.UNKNOWN }) " · hay datos incompletos" else ""}"
        val previous = evaluations.value.associate { it.evaluation.offer.id to it.evaluation.offer.signature }
        dismissed.entries.removeAll { (id, signature) -> tracked.none { it.offer.id == id && it.offer.signature == signature } }
        withContext(NonCancellable) {
            results.forEach { result -> if(previous[result.evaluation.offer.id] != result.evaluation.offer.signature) ledger.offer(result.evaluation) }
            if(active.value && revision == screenRevision) evaluations.value = results.filterNot { dismissed[it.evaluation.offer.id] == it.evaluation.offer.signature }
        }
    }
    fun captureAcceptance(platform: Platform, bounds: ScreenBounds?, text: String, currentNodes: List<ScreenText>? = null): ObservedAcceptance? =
        if(active.value) acceptanceTracker.capture(platform, bounds, text, SystemClock.elapsedRealtime(), currentNodes) else null

    fun rejectOffer(platform: Platform, bounds: ScreenBounds?) {
        val candidates = evaluations.value.filter { !it.evaluation.offer.simulated && it.evaluation.offer.platform == platform }
        val value = acceptedEvaluation(candidates, bounds, null) ?: candidates.singleOrNull()?.takeIf { item ->
            val card = item.cardBounds
            card == null || bounds == null || ScreenBounds(card.left - card.width / 6, card.top - card.height / 6,
                card.right + card.width / 6, card.bottom + card.height / 6).contains(bounds.left + bounds.width / 2, bounds.centerY)
        }?.evaluation
        value?.offer?.id?.let { acceptanceTracker.remove(it); dismiss(it) }
    }
    fun expireOffers(now: Long = System.currentTimeMillis()) {
        evaluations.value = evaluations.value.filter { it.evaluation.offer.simulated || now - it.evaluation.offer.timestamp in 0..60_000 }
    }

    suspend fun recordAcceptance(value: ObservedAcceptance) {
        if (!permitsScreenReading(value.evaluation.offer.platform) || prefs.owner.first() != value.owner ||
            SystemClock.elapsedRealtime() - value.observedAt !in 0..5_000 ||
            !prefs.entitlement.first().permitsAnalysis(System.currentTimeMillis())) return
        withContext(OwnerScope(value.owner)) { ledger.pending(value.evaluation, automatic = true) }
        // Once one ride is accepted, the other visible offers are no longer actionable.
        evaluations.value.forEach { dismissed[it.evaluation.offer.id] = it.evaluation.offer.signature }
        clearVisibleOffers()
        acceptanceTracker.clear()
    }
    suspend fun simulate() {
        val config = prefs.config.first(); config.validate()
        val platform = config.enabled.first()
        val fare = (config.greenKm + config.maintenancePerKm + config.energyPrice.divide(java.math.BigDecimal.valueOf(config.efficiency), java.math.MathContext.DECIMAL128)) * java.math.BigDecimal.TEN
        evaluations.value = listOf(ScreenEvaluation(Profitability.evaluate(Offer(platform = platform, country = config.country, fare = fare,
            pickupKm = 1.0, tripKm = 9.0, pickupMinutes = if(platform == Platform.INDRIVE) null else 2.0,
            tripMinutes = if(platform == Platform.INDRIVE) null else 18.0, simulated = true,
            paymentMethod = if(platform == Platform.INDRIVE) config.inDrivePayments.first() else PaymentMethod.UNKNOWN,
            serviceType = if(platform == Platform.INDRIVE) config.inDriveServices.first() else ServiceType.UNKNOWN), config)))
    }
    fun dismiss(id: String) {
        evaluations.value.firstOrNull { it.evaluation.offer.id == id }?.let { dismissed[id] = it.evaluation.offer.signature }
        evaluations.value = evaluations.value.filterNot { it.evaluation.offer.id == id }
    }
    fun screenChanged() {
        screenRevision++
        overlaySafety.value = null
        lastCompleteAccessibilityAt = 0L
        lastOcrAt = 0L
        if(evaluations.value.any { !it.evaluation.offer.simulated }) evaluations.value = emptyList()
    }
    fun clearVisibleOffers() { screenChanged(); evaluations.value = emptyList() }
    fun clear() { screenChanged(); evaluations.value = emptyList(); tracker.clear(); acceptanceTracker.clear(); dismissed.clear() }
    fun interrupt(reason: String) = stop(reason, unexpected=true)
    fun stop(reason: String = "Detector detenido", unexpected: Boolean = false) {
        val notify=unexpected&&active.value
        // Publish the reason before observers react to the stopped state and destroy the service.
        message.value = reason; active.value = false; starting.value = false; clear(); foregroundPackage.value = null
        android.util.Log.i("ConvieneRadar", "Radar detenido: $reason")
        stopObserver?.invoke(reason,notify)
    }
}

fun notification(context: Context, channel: String, title: String, stopClass: Class<out Service>, stopAction: String = "STOP"): Notification {
    val manager = context.getSystemService(NotificationManager::class.java)
    manager.createNotificationChannel(NotificationChannel(channel, "Conviene: análisis local", NotificationManager.IMPORTANCE_LOW))
    val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    val stop = PendingIntent.getService(context, channel.hashCode(), Intent(context, stopClass).setAction(stopAction), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    return NotificationCompat.Builder(context, channel).setSmallIcon(R.drawable.ic_conviene).setContentTitle(title)
        .setContentText("Procesamiento local · Toca para abrir Conviene").setContentIntent(open).setOngoing(true)
        .addAction(0, "Detener", stop).build()
}

@AndroidEntryPoint class RadarService : Service() {
    @Inject lateinit var radar: Radar
    @Inject lateinit var prefs: Preferences
    @Inject lateinit var overlay: OverlayController
    @Inject lateinit var offerNotifications: OfferNotifications
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val sounds by lazy { OfferSounds(this, scope) }
    private var startJob: Job? = null
    private var observing = false
    private var latestStartId = 0
    private val interruptions by lazy {RadarStopNotifications(this)}
    private val stopped: (String, Boolean) -> Unit = {reason,unexpected->interruptions.stopped(reason,unexpected)}
    override fun onCreate() {
        super.onCreate()
        radar.stopObserver=stopped
        // Android requires foreground promotion immediately, before async validation completes.
        startForeground(NOTIFICATION_ID, notification(this, "radar", "Conviene: iniciando", RadarService::class.java))
    }
    private fun observeSession() {
        if(observing) return
        observing = true
        scope.launch {
            combine(radar.evaluations, prefs.owner, prefs.offerCarAlerts) { values, owner, enabled ->
                offerNotifications.update(values.map { it.evaluation }, owner, enabled)
            }.collect()
        }
        scope.launch {
            combine(radar.evaluations, prefs.offerSounds) { values, enabled -> values to enabled }
                .collect { (values, enabled) -> sounds.update(values.map { it.evaluation }, enabled) }
        }
        scope.launch {
            radar.notificationTitle.collect { title ->
                if(title == null) {
                    // A queued idle emission must not stop a newer start request.
                    if(!radar.active.value && !radar.starting.value && radar.evaluations.value.none { it.evaluation.offer.simulated }) finishSession()
                }
                else getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID,
                    notification(this@RadarService, "radar", title, RadarService::class.java))
            }
        }
        scope.launch {
            while (isActive) {
                val entitlement = prefs.entitlement.first()
                if (radar.active.value && !prefs.screenReadingConsent.first()) {
                    radar.interrupt("Se retiró el consentimiento; revisa el aviso de lectura de pantalla."); break
                }
                if (radar.active.value && !entitlement.permitsAnalysis(System.currentTimeMillis())) {
                    radar.interrupt(if(BuildConfig.DIRECT_DISTRIBUTION)
                        "Tu acceso venció o necesita verificarse. Actualiza tu acceso; para renovar, habla con tu distribuidor."
                    else "Tu acceso Premium venció o necesita verificarse."); break
                }
                if(radar.active.value && !accessibilityEnabled(this@RadarService)) {
                    radar.interrupt("Se desactivó el servicio de accesibilidad."); break
                }
                if (!Settings.canDrawOverlays(this@RadarService)) { radar.interrupt("Se retiró el permiso para mostrar la tarjeta flotante."); break }
                radar.expireOffers()
                delay(1000)
            }
        }
        scope.launch { radar.evaluations.collectLatest { values ->
            if (values.isNotEmpty()) {
                overlay.show(values)
                // Spatial badges belong to the currently visible cards, not a fixed-duration popup.
                if(values.any { it.cardBounds != null }) awaitCancellation()
                delay(prefs.config.first().overlaySeconds * 1000L)
                while(!overlay.captureReady) delay(100) // Never remove a popup while the driver is moving it.
                overlay.hide()
                if(values.all { it.evaluation.offer.simulated }) {
                    radar.evaluations.value = emptyList()
                    if(!radar.active.value) radar.stop("Simulación finalizada; el detector permanece detenido")
                }
            } else overlay.hide()
        } }
        // Geometry updates must not restart the offer's display timeout or recreate its actions.
        scope.launch {
            radar.overlaySafety.collectLatest { safety ->
                overlay.expireSafety()
                if (safety != null) {
                    delay(2_001)
                    overlay.expireSafety()
                }
            }
        }
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        latestStartId = startId
        if(intent==null) {
            radar.starting.value=true
            startJob=scope.launch {
                try {
                    val reason=interruptions.recover(prefs.owner.first(),serviceRestart=true)
                    radar.stop(reason ?: "Detector detenido")
                } catch(error: CancellationException) {throw error}
                catch(_:Exception) {radar.stop("No se pudo recuperar la sesión anterior; revisa el radar e inícialo de nuevo")}
                finishSession()
            }
            return START_NOT_STICKY
        }
        when(intent?.action) {
            ACTION_START, ACTION_SIMULATE -> {
                radar.starting.value = true
                startJob?.cancel()
                startJob = scope.launch {
                    try {
                        require(prefs.account.first()!=null) { "Inicia sesión en Conviene" }
                        prefs.config.first().validate()
                        require(Settings.canDrawOverlays(this@RadarService)) { "Falta permiso para mostrar la tarjeta" }
                        if(intent.action == ACTION_START) {
                            require(prefs.screenReadingConsent.first()) { "Acepta el aviso de lectura desde Accesibilidad en Inicio" }
                            require(prefs.entitlement.first().permitsAnalysis(System.currentTimeMillis())) { "Activa o verifica tu acceso Premium" }
                            require(accessibilityEnabled(this@RadarService)) { "Accesibilidad desactivada; vuelve a conceder el permiso" }
                            require(radar.accessibilityConnected.value) { "Accesibilidad sin conexión; desactiva y vuelve a activar el servicio de Conviene" }
                            radar.clear()
                            radar.message.value = "Detector activo · compatibilidad de plataformas pendiente de pruebas reales"
                            interruptions.started(prefs.owner.first())
                            radar.active.value = true
                        } else {
                            if(!radar.active.value) radar.message.value = "Simulación; no se registra en finanzas"
                            radar.simulate()
                        }
                        radar.starting.value = false
                        observeSession()
                    } catch(e: CancellationException) { throw e }
                    catch(e: Exception) {
                        radar.interrupt(e.message ?: "No se pudo iniciar el detector")
                        finishSession()
                    }
                }
            }
            else -> { startJob?.cancel(); radar.stop(); finishSession() }
        }
        // Android may restart the service after process death only to report the interruption, never to resume analysis.
        return if(intent.action==ACTION_START || radar.active.value) START_STICKY else START_NOT_STICKY
    }
    private fun finishSession() {
        if(stopSelfResult(latestStartId)) stopForeground(STOP_FOREGROUND_REMOVE)
    }
    override fun onDestroy() {
        offerNotifications.clear()
        sounds.stop()
        val reason = if(radar.active.value || radar.starting.value) "El servicio del detector se detuvo; vuelve a iniciarlo" else radar.message.value
        radar.interrupt(reason)
        if(radar.stopObserver === stopped) radar.stopObserver=null
        stopForeground(STOP_FOREGROUND_REMOVE)
        overlay.hide(); stopService(Intent(this, CaptureService::class.java)); scope.cancel(); super.onDestroy()
    }
    override fun onBind(intent: Intent?) = null
    companion object {
        const val ACTION_START = "com.fadetechs.conviene.START_RADAR"
        const val ACTION_SIMULATE = "com.fadetechs.conviene.SIMULATE_RADAR"
        const val NOTIFICATION_ID = 100
    }
}
