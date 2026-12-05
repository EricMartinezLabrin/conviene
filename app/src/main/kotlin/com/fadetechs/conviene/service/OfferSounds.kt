package com.fadetechs.conviene.service

import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import com.fadetechs.conviene.R
import com.fadetechs.conviene.core.Evaluation
import com.fadetechs.conviene.core.Level
import kotlinx.coroutines.*
import kotlin.coroutines.resume

/** Owned by RadarService. Audio uses Android's current media route, including car Bluetooth. */
internal class OfferSounds(context: Context, private val scope: CoroutineScope) {
    private val context = context.applicationContext
    private val audio = context.getSystemService(AudioManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val gate = OfferSoundGate()
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    private var playback: Job? = null

    fun update(values: List<Evaluation>, enabled: Boolean) {
        // Consume muted events too: switching sound on must not replay an old card.
        val fresh = gate.fresh(values)
        if (!enabled || values.isEmpty()) { stop(); return }
        if (fresh.isEmpty()) return
        stop()
        playback = scope.launch {
            var focus: AudioFocusRequest? = null
            try {
                if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL || audio.getStreamVolume(AudioManager.STREAM_MUSIC) == 0 ||
                    notifications.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL) return@launch
                val owner = currentCoroutineContext().job
                focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(attributes)
                    .setOnAudioFocusChangeListener({ change -> if (change < 0) owner.cancel() }, Handler(Looper.getMainLooper()))
                    .build()
                if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return@launch
                fresh.forEachIndexed { index, level ->
                    if (index > 0) delay(150)
                    withTimeout(2000) {
                        play(when (level) {
                            Level.HIGH -> R.raw.offer_positive
                            Level.MEDIUM -> R.raw.offer_neutral
                            Level.LOW -> R.raw.offer_negative
                            Level.UNKNOWN -> return@withTimeout
                        })
                    }
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                // Audio hardware/focus failures must never stop offer analysis or the overlay.
                android.util.Log.w("OfferSounds", "Alert audio unavailable; radar continues")
            } finally { focus?.let { runCatching { audio.abandonAudioFocusRequest(it) } } }
        }
    }

    private suspend fun play(resource: Int) {
        currentCoroutineContext().ensureActive()
        val player = MediaPlayer.create(context, resource, attributes, 0) ?: return
        try {
            suspendCancellableCoroutine<Unit> { continuation ->
                player.setOnCompletionListener { if (continuation.isActive) continuation.resume(Unit) }
                player.setOnErrorListener { _, _, _ ->
                    if (continuation.isActive) continuation.resume(Unit)
                    true
                }
                player.start()
            }
        } finally { player.release() }
    }

    fun stop() { playback?.cancel(); playback = null }
}
