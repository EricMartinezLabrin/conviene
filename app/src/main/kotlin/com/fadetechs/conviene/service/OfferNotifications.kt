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
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import androidx.car.app.notification.CarAppExtender
import androidx.car.app.notification.CarNotificationManager
import com.fadetechs.conviene.BuildConfig
import com.fadetechs.conviene.MainActivity
import com.fadetechs.conviene.R
import com.fadetechs.conviene.core.*
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Opt-in offer alerts. The car host decides visibility and available actions. */
@Singleton class OfferNotifications @Inject constructor(@ApplicationContext private val context: Context, private val radar: Radar) {
    private data class Entry(val ticket: OfferActionTicket, var dismissed: Boolean = false)
    private val entries = linkedMapOf<String, Entry>()
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val carManager = CarNotificationManager.from(context)
    private var carConnected = false
    private var owner: String? = null
    internal var acceptanceHandler: ((OfferActionTicket) -> Unit)? = null

    fun update(values: List<Evaluation>, currentOwner: String, enabled: Boolean, connected: Boolean = false) {
        val connectionChanged = connected != carConnected
        carConnected = connected
        if (!enabled || currentOwner == "legacy") { clear(); return }
        if (owner != currentOwner) { clear(); owner = currentOwner }
        val shown = values.take(20)
        val ids = shown.map { it.offer.id }.toSet()
        entries.keys.filter { it !in ids }.toList().forEach { id -> entries.remove(id); manager.cancel(tag(id), ID) }
        shown.forEach { value ->
            val id = value.offer.id
            val old = entries[id]
            if (old != null && old.ticket.evaluation.offer.signature == value.offer.signature && old.ticket.evaluation.level == value.level) {
                if (connectionChanged && old.ticket.expiresAt > SystemClock.elapsedRealtime()) post(old)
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
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Ofertas de viaje · Android Auto", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Avisos del asistente Conviene. La presentación en el auto depende de Android Auto."
            setSound(null, null) // RadarService already owns the three verdict sounds.
            enableVibration(false)
        })
        manager.createNotificationChannel(NotificationChannel(PHONE_CHANNEL, "Ofertas en el teléfono · auto conectado", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Sin ventana emergente en el teléfono mientras Android Auto está conectado."
            setSound(null, null)
            enableVibration(false)
        })
    }

    private fun actionIntent(ticket: OfferActionTicket, action: String, mutable: Boolean = false): PendingIntent {
        val intent = Intent(context, OfferActionReceiver::class.java).setAction(action)
            .setData(Uri.Builder().scheme("conviene-offer").authority("action").appendPath(ticket.token).appendPath(action.substringAfterLast('.')).build())
            .putExtra(TOKEN, ticket.token)
        val mutability = if (mutable && Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else if (mutable) 0 else PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or mutability)
    }

    private fun post(entry: Entry) {
        if (!canNotify() || entry.dismissed) return
        val ticket = entry.ticket
        val value = ticket.evaluation
        val actionable = BuildConfig.DEBUG && !value.offer.simulated && value.offer.platform == Platform.DIDI && value.level != Level.UNKNOWN
        val summary = offerNotificationText(value)
        val title = "${if(value.offer.simulated) "PRUEBA · " else ""}${value.level.label()}"
        val assistant = Person.Builder().setName("Asistente Conviene").setKey("conviene-assistant").setBot(true).build()
        val user = Person.Builder().setName("Tú").setKey("local-driver").build()
        val style = NotificationCompat.MessagingStyle(user).setConversationTitle(title).setGroupConversation(false)
            .addMessage(summary, value.offer.timestamp, assistant)
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val read = NotificationCompat.Action.Builder(0, "Marcar como leído", actionIntent(ticket, READ))
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ).setShowsUserInterface(false).build()
        val builder = NotificationCompat.Builder(context, if (carConnected) PHONE_CHANNEL else CHANNEL).setSmallIcon(R.drawable.ic_conviene)
            .setContentTitle(title).setContentText(summary).setStyle(style).setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH).setOnlyAlertOnce(true).setLocalOnly(false)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setContentIntent(open)
            .setDeleteIntent(actionIntent(ticket, READ)).setTimeoutAfter((ticket.expiresAt - SystemClock.elapsedRealtime()).coerceAtLeast(1))
            .setColor(when(value.level) { Level.HIGH -> Color.rgb(34,197,94); Level.MEDIUM -> Color.rgb(245,158,11); Level.LOW -> Color.rgb(239,68,68); Level.UNKNOWN -> Color.GRAY })
            .addAction(read)
            .extend(CarAppExtender.Builder().setContentTitle(title).setContentText(summary)
                .setImportance(NotificationManager.IMPORTANCE_HIGH).build())
        if (actionable) {
            // A phone button and the car's standard voice reply are distinct actions.
            builder.addAction(NotificationCompat.Action.Builder(0, "Aceptar viaje", actionIntent(ticket, ACCEPT)).setShowsUserInterface(false).build())
        }
        builder.addAction(NotificationCompat.Action.Builder(0, "Responder", actionIntent(ticket, REPLY, mutable = true))
            .addRemoteInput(RemoteInput.Builder(REPLY_TEXT).setLabel(if(actionable) "Di: aceptar viaje" else "Di: leído").build())
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY).setShowsUserInterface(false)
            .setAllowGeneratedReplies(false).build())
        try { channel(); carManager.notify(tag(value.offer.id), ID, builder) }
        catch (_: SecurityException) { radar.message.value = "Permite las notificaciones para recibir avisos de ofertas" }
    }

    internal fun receive(intent: Intent) {
        if (intent.action !in setOf(ACCEPT, REPLY, READ)) return
        val token = intent.getStringExtra(TOKEN) ?: return
        val entry = entries.values.singleOrNull { it.ticket.token == token } ?: return
        val reply = if(intent.action == REPLY) RemoteInput.getResultsFromIntent(intent)?.getCharSequence(REPLY_TEXT) else null
        if (intent.action == READ || reply?.toString()?.trim()?.lowercase(java.util.Locale.ROOT) in setOf("leído", "leido", "ok")) {
            entry.dismissed = true
            manager.cancel(tag(entry.ticket.evaluation.offer.id), ID)
            return
        }
        // Release supports reading/dismissing alerts, never requesting a click in another app.
        if (!BuildConfig.DEBUG) return
        if (intent.action == REPLY && !isAcceptReply(reply)) {
            finish(entry.ticket, "No se aceptó. La respuesta debe ser: aceptar viaje")
            return
        }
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
            manager.notify(tag(ticket.evaluation.offer.id), ID, NotificationCompat.Builder(context, if (carConnected) PHONE_CHANNEL else CHANNEL)
                .setSmallIcon(R.drawable.ic_conviene).setContentTitle("Conviene · DiDi").setContentText(message)
                .setStyle(NotificationCompat.BigTextStyle().bigText(message)).setOnlyAlertOnce(true).setAutoCancel(true).setTimeoutAfter(8000).build())
        } catch (_: SecurityException) { /* Keep the result in the radar status. */ }
    }

    fun clear() {
        entries.keys.forEach { manager.cancel(tag(it), ID) }
        entries.clear(); owner = null
    }

    private fun tag(id: String) = "conviene-offer:$id"
    companion object {
        private const val CHANNEL = "offer_auto_debug_v1"
        private const val PHONE_CHANNEL = "offer_phone_in_car_v1"
        private const val ID = 102
        internal const val TOKEN = "offer_action_token"
        internal const val REPLY_TEXT = "offer_reply"
        internal const val ACCEPT = "com.fadetechs.conviene.OFFER_ACCEPT"
        internal const val REPLY = "com.fadetechs.conviene.OFFER_REPLY"
        internal const val READ = "com.fadetechs.conviene.OFFER_READ"
    }
}

@AndroidEntryPoint class OfferActionReceiver : BroadcastReceiver() {
    @Inject lateinit var notifications: OfferNotifications
    override fun onReceive(context: Context, intent: Intent) { notifications.receive(intent) }
}
