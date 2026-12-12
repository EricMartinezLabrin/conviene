package com.fadetechs.conviene.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.KeyguardManager
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.os.PowerManager
import android.view.Display
import android.view.accessibility.*
import com.fadetechs.conviene.core.*
import com.fadetechs.conviene.data.Preferences
import com.fadetechs.conviene.BuildConfig
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import javax.inject.Inject
import kotlin.coroutines.resume

@AndroidEntryPoint class OfferAccessibilityService : AccessibilityService() {
    @Inject lateinit var radar: Radar
    @Inject lateinit var preferences: Preferences
    @Inject lateinit var ocr: ScreenOcr
    @Inject lateinit var overlay: OverlayController
    @Inject lateinit var offerNotifications: OfferNotifications
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var debounce: Job? = null
    private var captureLoop: Job? = null
    private var hasScreenReadingConsent = false
    private var enabledPlatforms = emptySet<Platform>()
    private val acceptFromNotification: (OfferActionTicket) -> Unit = { ticket -> scope.launch { acceptVisibleDidiOffer(ticket) }; Unit }
    private fun focusedWindow() = windows.firstOrNull { it.isFocused } ?: windows.firstOrNull { it.isActive }
    private fun focusedRoot() = focusedWindow()?.root ?: rootInActiveWindow
    override fun onServiceConnected() {
        super.onServiceConnected()
        radar.accessibilityConnected.value = true
        offerNotifications.acceptanceHandler = acceptFromNotification
        scope.launch {
            preferences.screenReadingConsent.catch { emit(false) }.collect { accepted ->
                hasScreenReadingConsent = accepted
                if (!accepted) {
                    debounce?.cancel()
                    if (radar.active.value) radar.interrupt("Se retiró el consentimiento; revisa el aviso de lectura de pantalla.")
                }
            }
        }
        scope.launch {
            preferences.config.catch { enabledPlatforms = emptySet() }.collect { enabledPlatforms = it.enabled }
        }
        radar.nativeCaptureAvailable.value = Build.VERSION.SDK_INT >= 30 && serviceInfo.capabilities and AccessibilityServiceInfo.CAPABILITY_CAN_TAKE_SCREENSHOT != 0
        captureLoop?.cancel()
        captureLoop = scope.launch {
            while(isActive) {
                try {
                    if(!radar.active.value) {
                        radar.ocrStatus.value = "OCR en espera: inicia el radar"
                    } else if(hasScreenReadingConsent && !radar.capturing.value) {
                        if(Build.VERSION.SDK_INT >= 30 && radar.nativeCaptureAvailable.value) {
                            val pkg = focusedRoot()?.packageName?.toString()
                            radar.foregroundPackage.value = pkg
                            val platform = pkg?.let(Platform::fromPackage)
                            val config = preferences.config.first()
                            if(platform != null && platform in config.enabled && getSystemService(PowerManager::class.java).isInteractive && preferences.entitlement.first().permitsAnalysis(System.currentTimeMillis())) {
                                captureNative(platform)
                            } else {
                                radar.ocrStatus.value = "OCR automático: esperando una plataforma habilitada"
                            }
                        } else if(Build.VERSION.SDK_INT >= 30) {
                            radar.ocrStatus.value = "Reactiva el servicio de accesibilidad para habilitar capturas, o autoriza OCR manual"
                        }
                    }
                } catch(e: CancellationException) { throw e }
                catch(_: Exception) { radar.ocrStatus.value = "No se pudo leer la pantalla por accesibilidad; puedes autorizar OCR manual" }
                delay(1000)
            }
        }
    }
    @androidx.annotation.RequiresApi(30)
    private suspend fun captureNative(platform: Platform) {
        if(!overlay.captureReady || !radar.permitsScreenReading(platform)) return
        val revision = radar.screenRevision
        radar.ocrStatus.value = "Accesibilidad: solicitando captura"
        val result = overlay.withoutOverlay { withTimeoutOrNull(3000) { requestScreenshot() } }
        if(result == null) {
            if(radar.ocrStatus.value == "Accesibilidad: solicitando captura") radar.ocrStatus.value = "La captura de accesibilidad no respondió; puedes autorizar OCR manual"
            return
        }
        val bitmap = try {
            withContext(Dispatchers.Default) {
                val hardware = requireNotNull(Bitmap.wrapHardwareBuffer(result.hardwareBuffer, result.colorSpace))
                try { requireNotNull(hardware.copy(Bitmap.Config.ARGB_8888, true)) } finally { hardware.recycle() }
            }
        } finally { result.hardwareBuffer.close() }
        try { ocr.read(bitmap, platform, revision, emptyList(), "OCR por accesibilidad") }
        finally { bitmap.recycle() }
    }
    @androidx.annotation.RequiresApi(30)
    private suspend fun requestScreenshot(): ScreenshotResult? = suspendCancellableCoroutine { continuation ->
        if (!hasScreenReadingConsent || !radar.active.value) {
            continuation.resume(null)
            return@suspendCancellableCoroutine
        }
        try {
            takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
                override fun onSuccess(result: ScreenshotResult) {
                    if(continuation.isActive) continuation.resume(result) else result.hardwareBuffer.close()
                }
                override fun onFailure(errorCode: Int) {
                    if(!continuation.isActive) return
                    if(errorCode == ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS) {
                        radar.nativeCaptureAvailable.value = false
                        radar.ocrStatus.value = "Android no concedió capturas: desactiva y reactiva la accesibilidad de Conviene"
                    } else radar.ocrStatus.value = "Android rechazó la captura de accesibilidad ($errorCode); puedes autorizar OCR manual"
                    if(continuation.isActive) continuation.resume(null)
                }
            })
        } catch(_: SecurityException) {
            radar.nativeCaptureAvailable.value = false
            radar.ocrStatus.value = "Reactiva la accesibilidad de Conviene para conceder capturas de pantalla"
            if(continuation.isActive) continuation.resume(null)
        }
    }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || !radar.active.value || !hasScreenReadingConsent) return
        // DiDi also presents offers in focused TYPE_SYSTEM / APPLICATION_OVERLAY windows.
        val activeWindow = focusedWindow()
        val root = activeWindow?.root ?: rootInActiveWindow
        val pkg = root?.packageName?.toString() ?: event.packageName?.toString()?.takeIf { activeWindow?.id == event.windowId }
        radar.foregroundPackage.value = pkg
        val platform = pkg?.let(Platform::fromPackage) ?: run {
            debounce?.cancel()
            if(pkg != packageName || radar.evaluations.value.none { it.evaluation.offer.simulated }) radar.clearVisibleOffers()
            return
        }
        if (platform !in enabledPlatforms) {
            debounce?.cancel()
            radar.clear()
            return
        }
        if(event.packageName?.toString() == packageName && pkg != packageName) return
        if(event.packageName?.toString() == pkg && (event.eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED || event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)) radar.screenChanged()
        if (event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED && event.packageName?.toString() == pkg) {
            val source = event.source
            val labels = event.text.map { it.toString() } + listOfNotNull(source?.text?.toString(), source?.contentDescription?.toString()) +
                source?.let { screenTexts(visibleNodes(it)).map(ScreenText::text) }.orEmpty()
            val directLabels = event.text.map { it.toString() } + listOfNotNull(source?.text?.toString(), source?.contentDescription?.toString())
            val rejected = directLabels.any { isOfferRejection(it) } || source?.viewIdResourceName?.let { isOfferRejection("", it) } == true
            if(rejected) radar.rejectOffer(platform, source?.let(::nodeBounds))
            val acceptedText = if(rejected) null else offerAcceptanceText(labels)
            if(acceptedText != null) {
                // Capture before launching: subsequent window events may clear the visible cards.
                val candidate = radar.captureAcceptance(platform, source?.let(::nodeBounds), acceptedText, root?.let { screenTexts(visibleNodes(it)) })
                if(candidate != null) scope.launch {
                    try { radar.recordAcceptance(candidate) }
                    catch(e: CancellationException) { throw e }
                    catch(_: Exception) { radar.message.value = "No se pudo guardar el viaje detectado; revísalo en Finanzas" }
                }
            }
        }
        // Read the latest tree periodically; continuous map updates must not postpone every scan.
        if(debounce?.isActive == true) return
        debounce = scope.launch {
            delay(150)
            if (!radar.permitsScreenReading()) return@launch
            val currentRoot = focusedRoot() ?: run { radar.process(platform, emptyList()); return@launch }
            if (currentRoot.packageName?.toString() != pkg) return@launch
            val revision = radar.screenRevision
            radar.process(platform, screenTexts(visibleNodes(currentRoot)), revision = revision)
        }
    }
    private fun visibleNodes(root: AccessibilityNodeInfo): List<AccessibilityNodeInfo> = buildList {
        var count = 0
        fun collect(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 50 || count++ > 1500) return
            if (node.isVisibleToUser) add(node)
            for (i in 0 until node.childCount) collect(node.getChild(i), depth + 1)
        }
        collect(root, 0)
    }
    private fun screenTexts(nodes: List<AccessibilityNodeInfo>): List<ScreenText> = nodes.mapNotNull { node ->
        val text = node.text?.toString()?.takeIf { it.isNotBlank() } ?: node.contentDescription?.toString()
        if (text.isNullOrBlank() && node.viewIdResourceName.isNullOrBlank()) null else {
            val rect = Rect(); node.getBoundsInScreen(rect)
            var target: AccessibilityNodeInfo? = node
            var depth = 0
            while (target != null && !target.isClickable && depth++ < 6) target = target.parent
            ScreenText(text.orEmpty(), rect.top, rect.left, node.viewIdResourceName, rect.right, rect.bottom,
                target?.takeIf { it.isClickable }?.let(::nodeBounds))
        }
    }
    private fun nodeBounds(node: AccessibilityNodeInfo): ScreenBounds? {
        val rect = Rect(); node.getBoundsInScreen(rect)
        return rect.takeUnless { it.isEmpty }?.let { ScreenBounds(it.left, it.top, it.right, it.bottom) }
    }
    private suspend fun acceptVisibleDidiOffer(ticket: OfferActionTicket) {
        fun reject(message: String) = offerNotifications.finish(ticket, "No se aceptó: $message")
        try {
            // Allow the phone notification shade to collapse, without opening or foregrounding an app.
            delay(250)
            if (!BuildConfig.DEBUG || !preferences.offerCarAlerts.first() || preferences.owner.first() != ticket.owner ||
                !radar.permitsScreenReading(Platform.DIDI) || !preferences.entitlement.first().permitsAnalysis(System.currentTimeMillis()) ||
                android.os.SystemClock.elapsedRealtime() >= ticket.expiresAt) { reject("el aviso ya no está autorizado o venció"); return }
            if (!getSystemService(PowerManager::class.java).isInteractive || getSystemService(KeyguardManager::class.java).isKeyguardLocked) {
                reject("el teléfono está bloqueado o apagado"); return
            }
            val revision = radar.screenRevision
            val root = focusedRoot()?.takeIf { it.packageName?.toString() == Platform.DIDI.packageName } ?: run { reject("DiDi no está visible"); return }
            val nodes = visibleNodes(root)
            val live = matchingOfferForAction(ticket, OfferParser().parseOffers(Platform.DIDI, ticket.evaluation.offer.country, screenTexts(nodes)))
                ?: run { reject("no se pudo verificar la misma oferta en pantalla"); return }
            val candidates = nodes.filter { node ->
                node.isEnabled && isDidiAcceptLabel(node.text?.toString() ?: node.contentDescription?.toString().orEmpty(), live.offer) &&
                    nodeBounds(node)?.let { bounds -> live.cardBounds?.contains(bounds.left + bounds.width / 2, bounds.centerY) ?: true } == true
            }.mapNotNull { label ->
                var target: AccessibilityNodeInfo? = label
                repeat(3) {
                    val node = target ?: return@repeat
                    if (!node.isClickable) target = node.parent
                }
                target?.takeIf { node -> node.isClickable && node.isEnabled && node.isVisibleToUser && node.packageName?.toString() == Platform.DIDI.packageName &&
                    nodeBounds(node)?.let { bounds -> live.cardBounds?.contains(bounds.left + bounds.width / 2, bounds.centerY) ?: true } == true }
            }.distinctBy { nodeBounds(it) }
            val target = candidates.singleOrNull() ?: run { reject("no hay un botón Aceptar accesible y único para esa oferta"); return }
            if (!preferences.offerCarAlerts.first() || !preferences.screenReadingConsent.first() || !preferences.entitlement.first().permitsAnalysis(System.currentTimeMillis()) || preferences.owner.first() != ticket.owner) {
                reject("cambiaron los permisos o la cuenta"); return
            }
            val latestRoot = focusedRoot()?.takeIf { it.packageName?.toString() == Platform.DIDI.packageName } ?: run { reject("DiDi ya no está visible"); return }
            val stillSame = matchingOfferForAction(ticket, OfferParser().parseOffers(Platform.DIDI, ticket.evaluation.offer.country, screenTexts(visibleNodes(latestRoot)))) != null
            if (!target.refresh() || !target.isVisibleToUser || !target.isEnabled ||
                !stillSame || !radar.active.value || getSystemService(KeyguardManager::class.java).isKeyguardLocked ||
                !getSystemService(PowerManager::class.java).isInteractive || android.os.SystemClock.elapsedRealtime() >= ticket.expiresAt ||
                focusedRoot()?.packageName?.toString() != Platform.DIDI.packageName || revision != radar.screenRevision ||
                radar.evaluations.value.none { it.evaluation.offer.id == ticket.evaluation.offer.id && it.evaluation.offer.signature == ticket.evaluation.offer.signature }) {
                reject("la pantalla cambió"); return
            }
            val sent = target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            offerNotifications.finish(ticket, if (sent) "Toque enviado a DiDi; aceptación del viaje aún no confirmada" else "DiDi no permitió pulsar Aceptar")
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { reject("no se pudo verificar o pulsar el botón") }
    }
    override fun onInterrupt() {
        debounce?.cancel()
        // Interrupting accessibility feedback does not necessarily disconnect the service.
        if(radar.active.value) radar.ocrStatus.value = "Lectura interrumpida temporalmente; esperando la siguiente pantalla"
    }
    private fun disconnected() {
        captureLoop?.cancel()
        debounce?.cancel()
        radar.accessibilityConnected.value = false
        radar.nativeCaptureAvailable.value = false
        if(offerNotifications.acceptanceHandler === acceptFromNotification) offerNotifications.acceptanceHandler = null
        if(radar.active.value) radar.interrupt("El servicio de accesibilidad se desconectó. Revisa o reinicia el permiso.")
    }
    override fun onUnbind(intent: android.content.Intent?): Boolean {
        disconnected()
        return super.onUnbind(intent)
    }
    override fun onDestroy() { disconnected(); scope.cancel(); super.onDestroy() }
}
