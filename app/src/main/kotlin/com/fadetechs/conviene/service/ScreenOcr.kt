package com.fadetechs.conviene.service

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.Log
import com.fadetechs.conviene.BuildConfig
import com.fadetechs.conviene.core.*
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

/** Both Android capture APIs feed the same local recognizer and spatial parser. */
@Singleton class ScreenOcr @Inject constructor(private val radar: Radar) {
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private val processing = Mutex()
    suspend fun read(bitmap: Bitmap, platform: Platform, revision: Long, overlays: List<ScreenBounds>, source: String) = processing.withLock {
        if(!radar.permitsScreenReading(platform) || radar.screenRevision != revision) return@withLock
        radar.ocrStatus.value = "$source: leyendo imagen ${bitmap.width}×${bitmap.height}"
        // Complete the native task before the caller recycles the bitmap, even on service shutdown.
        val result = withContext(NonCancellable + Dispatchers.Default) {
            val canvas = Canvas(bitmap)
            val paint = Paint().apply { color = Color.BLACK }
            overlays.forEach { canvas.drawRect(it.left.toFloat(), it.top.toFloat(), it.right.toFloat(), it.bottom.toFloat(), paint) }
            recognizer.process(InputImage.fromBitmap(bitmap, 0)).await()
        }
        if(!radar.active.value || radar.screenRevision != revision || radar.foregroundPackage.value != platform.packageName) return@withLock
        val textLines = result.textBlocks.flatMap { it.lines }.map { line ->
            ScreenText(line.text, line.boundingBox?.top ?: 0, line.boundingBox?.left ?: 0, right = line.boundingBox?.right, bottom = line.boundingBox?.bottom)
        }
        val lines = if(platform == Platform.INDRIVE) textLines + withContext(Dispatchers.Default) { InDrivePaymentReader.evidence(bitmap, textLines) } else textLines
        radar.ocrStatus.value = "$source: ${lines.size} líneas leídas"
        if(BuildConfig.DEBUG) Log.d("ConvieneReader", "$source platform=${platform.name} lines=${lines.size} revision=$revision")
        radar.process(platform, lines, fromOcr = true, revision = revision)
    }
}
