package com.fadetechs.conviene.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.os.PowerManager
import android.view.Display
import android.view.accessibility.*
import com.fadetechs.conviene.core.*
import com.fadetechs.conviene.data.Preferences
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
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var debounce: Job? = null
    private var captureLoop: Job? = null
    private var hasScreenReadingConsent = false
    private var enabledPlatforms = emptySet<Platform>()
    private fun focusedWindow() = windows.firstOrNull { it.isFocused } ?: windows.firstOrNull { it.isActive }
    private fun focusedRoot() = focusedWindow()?.root ?: rootInActiveWindow
    override fun onServiceConnected() {
        super.onServiceConnected()
        scope.launch {
            preferences.screenReadingConsent.catch { emit(false) }.collect { accepted ->
                hasScreenReadingConsent = accepted
                if (!accepted) {
                    debounce?.cancel()
                    if (radar.active.value) radar.stop("Acepta el aviso de lectura desde Accesibilidad en Inicio")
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
            if(pkg != packageName || radar.evaluations.value.none { it.evaluation.offer.simulated }) radar.clear()
            return
        }
        if (platform !in enabledPlatforms) {
            debounce?.cancel()
            radar.clear()
            return
        }
        if(event.packageName?.toString() == packageName && pkg != packageName) return
        if(event.packageName?.toString() == pkg && (event.eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED || event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)) radar.screenChanged()
        val acceptedText = event.text.map { it.toString().trim() }.firstOrNull { Regex("^(?:aceptar|confirmar)(?:\\s+\\$\\s*[0-9.,]+)?$", RegexOption.IGNORE_CASE).matches(it) }
        if (event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED && acceptedText != null) {
            val rect = Rect(); event.source?.getBoundsInScreen(rect)
            val bounds = rect.takeIf { !it.isEmpty }?.let { ScreenBounds(it.left, it.top, it.right, it.bottom) }
            scope.launch { radar.suggestAcceptance(bounds, acceptedText) }
        }
        // Read the latest tree periodically; continuous map updates must not postpone every scan.
        if(debounce?.isActive == true) return
        debounce = scope.launch {
            delay(150)
            if (!radar.permitsScreenReading()) return@launch
            val currentRoot = focusedRoot() ?: run { radar.process(platform, emptyList()); return@launch }
            if (currentRoot.packageName?.toString() != pkg) return@launch
            val texts = mutableListOf<ScreenText>()
            val revision = radar.screenRevision
            var count = 0
            fun collect(node: AccessibilityNodeInfo?, depth: Int) {
                if (node == null || depth > 50 || count++ > 1500) return
                if (node.isVisibleToUser) {
                    val rect = Rect(); node.getBoundsInScreen(rect)
                    val text = node.text?.toString()?.takeIf { it.isNotBlank() } ?: node.contentDescription?.toString()
                    if (!text.isNullOrBlank()) texts += ScreenText(text, rect.top, rect.left, node.viewIdResourceName, rect.right, rect.bottom)
                }
                for (i in 0 until node.childCount) collect(node.getChild(i), depth + 1)
            }
            collect(currentRoot, 0)
            radar.process(platform, texts, revision = revision)
        }
    }
    override fun onInterrupt() { debounce?.cancel(); if(radar.active.value) radar.stop("Accesibilidad interrumpida; vuelve a iniciar el detector") }
    override fun onDestroy() { scope.cancel(); radar.nativeCaptureAvailable.value = false; if(radar.active.value) radar.stop("Accesibilidad desconectada; vuelve a conceder el permiso"); super.onDestroy() }
}
