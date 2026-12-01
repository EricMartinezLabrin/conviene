package com.fadetechs.conviene.service

import android.app.*
import android.content.*
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.*
import android.os.*
import com.fadetechs.conviene.core.*
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.*
import javax.inject.Inject

@AndroidEntryPoint class CaptureService : Service() {
    @Inject lateinit var radar: Radar
    @Inject lateinit var ocr: ScreenOcr
    @Inject lateinit var overlay: OverlayController
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var captureJob: Job? = null
    private var startJob: Job? = null
    private val callback = object : MediaProjection.Callback() { override fun onStop() { radar.message.value = "Captura detenida; puedes iniciar otra sesión OCR"; stopSelf() } }
    override fun onBind(intent: Intent?) = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null || intent.action == "STOP") { stopSelf(); return START_NOT_STICKY }
        startForeground(101, notification(this, "capture", "Conviene: captura OCR autorizada", CaptureService::class.java))
        if (projection != null || startJob?.isActive == true) return START_NOT_STICKY
        startJob = scope.launch {
            try {
                if (!radar.permitsScreenReading()) {
                    radar.message.value = "Acepta el aviso de lectura desde Accesibilidad en Inicio"
                    stopSelf()
                    return@launch
                }
                beginProjection(intent)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                radar.message.value = "No se pudo comprobar el consentimiento; vuelve a intentar"
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }
    private fun beginProjection(intent: Intent) {
        try {
            @Suppress("DEPRECATION") val data = intent.getParcelableExtra<Intent>("data") ?: throw IllegalArgumentException("Sin autorización")
            projection = getSystemService(MediaProjectionManager::class.java).getMediaProjection(intent.getIntExtra("result", Activity.RESULT_CANCELED), data)
            projection!!.registerCallback(callback, Handler(Looper.getMainLooper()))
            val metrics = realScreenMetrics(this)
            reader = ImageReader.newInstance(metrics.widthPixels, metrics.heightPixels, PixelFormat.RGBA_8888, 2)
            display = projection!!.createVirtualDisplay("ConvieneOCR", metrics.widthPixels, metrics.heightPixels, metrics.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader!!.surface, object : VirtualDisplay.Callback() {
                    override fun onStopped() { stopSelf() }
                }, Handler(Looper.getMainLooper()))
            radar.capturing.value = true
            captureJob = scope.launch {
              while(isActive) {
                delay(700)
                val pkg = radar.foregroundPackage.value
                val platform = pkg?.let(Platform::fromPackage)
                val interactive = getSystemService(PowerManager::class.java).isInteractive
                if (!radar.permitsScreenReading()) { stopSelf(); break }
                if (platform == null || !interactive || !overlay.captureReady || !radar.permitsScreenReading(platform)) continue
                val revision = radar.screenRevision
                val image = if(radar.overlayBounds.value.isEmpty()) reader?.acquireLatestImage() else {
                    // Drain BEFORE hiding: the compositor may emit only one new frame for a static offer.
                    reader?.acquireLatestImage()?.close()
                    overlay.withoutOverlay { reader?.acquireLatestImage() }
                } ?: continue
                val bitmap = try {
                    val plane = image.planes[0]; val paddedWidth = image.width + (plane.rowStride - plane.pixelStride * image.width) / plane.pixelStride
                    val padded = Bitmap.createBitmap(paddedWidth, image.height, Bitmap.Config.ARGB_8888)
                    padded.copyPixelsFromBuffer(plane.buffer)
                    Bitmap.createBitmap(image.width, image.height, Bitmap.Config.ARGB_8888).also { cropped ->
                        android.graphics.Canvas(cropped).drawBitmap(padded, 0f, 0f, null); padded.recycle()
                    }
                } catch (_: Exception) { null } finally { image.close() }
                if (bitmap == null) continue
                try {
                    ocr.read(bitmap, platform, revision, emptyList(), "Captura autorizada")
                } catch(e: CancellationException) { throw e }
                catch (_: Exception) { radar.message.value = "No se pudo leer esta captura" }
                finally { bitmap.recycle() }
              }
            }
        } catch (_: Exception) { radar.message.value = "No se pudo iniciar OCR. Autoriza una nueva sesión"; stopSelf() }
    }
    override fun onDestroy() {
        startJob?.cancel(); captureJob?.cancel(); display?.release(); reader?.close()
        projection?.unregisterCallback(callback); projection?.stop()
        radar.capturing.value = false; scope.cancel(); super.onDestroy()
    }
}
