package com.fadetechs.conviene.service

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.fadetechs.conviene.BuildConfig
import com.fadetechs.conviene.MainActivity
import com.fadetechs.conviene.R
import com.fadetechs.conviene.core.*
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Opt-in, quiet offer notifications on the phone. */
@Singleton class OfferNotifications @Inject constructor(@ApplicationContext private val context: Context, private val radar: Radar) {
    private data class Entry(val ticket: OfferActionTicket, var dismissed: Boolean = false)
    private val entries = linkedMapOf<String, Entry>()
    private val manager = context.getSystemService(NotificationManager::class.java)
    private var owner: String? = null
    internal var acceptanceHandler: ((OfferActionTicket) -> Unit)? = null

    fun update(values: List<Evaluation>, currentOwner: String, enabled: Boolean) {
        if (!enabled || currentOwner == "legacy") { clear(); return }
        if (owner != currentOwner) { clear(); owner = currentOwner }
        val shown = values.take(20)
        val ids = shown.map { it.offer.id }.toSet()
        entries.keys.filter { it !in ids }.toList().forEach { id -> entries.remove(id); manager.cancel(tag(id), ID) }
        shown.forEach { value ->
            val id = value.offer.id
            val old = entries[id]
            if (old != null && old.ticket.evaluation.offer.signature == value.offer.signature && old.ticket.evaluation.level == value.level) {
                return@forEach
            }
            val remaining = (value.offer.timestamp + 60_000 - System.currentTimeMillis()).coerceIn(0, 60_000)
            val entry = Entry(OfferActionTicket(value, currentOwner, SystemClock.elapsedRealtime() + remaining))
            entries[id] = entry
            if (remaining > 0) post(entry) else manager.cancel(tag(id), ID)
        }
    }

    private fun canNotify() = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun channel() {
        // Preserve the existing quiet phone channel and the user's notification settings.
        manager.createNotificationChannel(NotificationChannel(PHONE_CHANNEL, "Ofertas en la barra de notificaciones", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Avisos de ofertas sin sonido ni ventana emergente en el teléfono."
            setSound(null, null)
            enableVibration(false)
        })
    }

    private fun actionIntent(ticket: OfferActionTicket, action: String): PendingIntent {
        val intent = Intent(context, OfferActionReceiver::class.java).setAction(action)
            .setData(Uri.Builder().scheme("conviene-offer").authority("action").appendPath(ticket.token).appendPath(action.substringAfterLast('.')).build())
            .putExtra(TOKEN, ticket.token)
        return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun post(entry: Entry) {
        if (!canNotify() || entry.dismissed) return
        val ticket = entry.ticket
        val value = ticket.evaluation
        val actionable = BuildConfig.DEBUG && !value.offer.simulated && value.offer.platform == Platform.DIDI && value.level != Level.UNKNOWN
        val summary = offerNotificationText(value)
        val title = "${if(value.offer.simulated) "PRUEBA · " else ""}${value.level.label()}"
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val dismiss = NotificationCompat.Action.Builder(0, "Descartar", actionIntent(ticket, READ))
            .setShowsUserInterface(false).build()
        val builder = NotificationCompat.Builder(context, PHONE_CHANNEL).setSmallIcon(R.drawable.ic_conviene)
            .setContentTitle(title).setContentText(summary).setStyle(NotificationCompat.BigTextStyle().bigText(summary))
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_LOW).setOnlyAlertOnce(true).setLocalOnly(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setContentIntent(open)
            .setDeleteIntent(actionIntent(ticket, READ)).setTimeoutAfter((ticket.expiresAt - SystemClock.elapsedRealtime()).coerceAtLeast(1))
            .setColor(when(value.level) { Level.HIGH -> Color.rgb(34,197,94); Level.MEDIUM -> Color.rgb(245,158,11); Level.LOW -> Color.rgb(239,68,68); Level.UNKNOWN -> Color.GRAY })
            .addAction(dismiss)
        if (actionable) {
            // Experimental, explicit acceptance remains available only in debug on the phone.
            builder.addAction(NotificationCompat.Action.Builder(0, "Aceptar viaje", actionIntent(ticket, ACCEPT)).setShowsUserInterface(false).build())
        }
        try { channel(); manager.notify(tag(value.offer.id), ID, builder.build()) }
        catch (_: SecurityException) { radar.message.value = "Permite las notificaciones para recibir avisos de ofertas" }
    }

    internal fun receive(intent: Intent) {
        if (intent.action !in setOf(ACCEPT, READ)) return
        val token = intent.getStringExtra(TOKEN) ?: return
        val entry = entries.values.singleOrNull { it.ticket.token == token } ?: return
        if (intent.action == READ) {
            entry.dismissed = true
            manager.cancel(tag(entry.ticket.evaluation.offer.id), ID)
            return
        }
        // Release supports reading/dismissing alerts, never requesting a click in another app.
        if (!BuildConfig.DEBUG) return
        if (!radar.active.value || !entry.ticket.consume(token, owner.orEmpty(), radar.evaluations.value.map { it.evaluation }, SystemClock.elapsedRealtime())) {
            finish(entry.ticket, "No se aceptó: la oferta cambió, venció o ya se intentó")
            return
        }
        acceptanceHandler?.invoke(entry.ticket) ?: finish(entry.ticket, "No se aceptó: accesibilidad desconectada")
    }

    internal fun finish(ticket: OfferActionTicket, message: String) {
        val entry = entries[ticket.evaluation.offer.id]?.takeIf { it.ticket === ticket } ?: return
        radar.message.value = message
        entry.dismissed = true
        if (!canNotify()) return
        try {
            channel()
            manager.notify(tag(ticket.evaluation.offer.id), ID, NotificationCompat.Builder(context, PHONE_CHANNEL)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setSmallIcon(R.drawable.ic_conviene).setContentTitle("Conviene · DiDi").setContentText(message)
                .setStyle(NotificationCompat.BigTextStyle().bigText(message)).setLocalOnly(true)
                .setOnlyAlertOnce(true).setAutoCancel(true).setTimeoutAfter(8000).build())
        } catch (_: SecurityException) { /* Keep the result in the radar status. */ }
    }

    fun clear() {
        entries.keys.forEach { manager.cancel(tag(it), ID) }
        entries.clear(); owner = null
    }

    private fun tag(id: String) = "conviene-offer:$id"
    companion object {
        private const val PHONE_CHANNEL = "offer_phone_quiet_v2"
        private const val ID = 102
        internal const val TOKEN = "offer_action_token"
        internal const val ACCEPT = "com.fadetechs.conviene.OFFER_ACCEPT"
        internal const val READ = "com.fadetechs.conviene.OFFER_READ"
    }
}

@AndroidEntryPoint class OfferActionReceiver : BroadcastReceiver() {
    @Inject lateinit var notifications: OfferNotifications
    override fun onReceive(context: Context, intent: Intent) { notifications.receive(intent) }
}
