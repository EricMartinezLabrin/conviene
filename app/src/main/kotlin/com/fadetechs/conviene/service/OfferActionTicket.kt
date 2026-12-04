package com.fadetechs.conviene.service

import com.fadetechs.conviene.core.*
import java.util.UUID

/** In-memory capability, tied to one account, one exact offer and an elapsed-time deadline. */
internal class OfferActionTicket(val evaluation: Evaluation, val owner: String, val expiresAt: Long) {
    val token: String = UUID.randomUUID().toString()
    private var consumed = false

    fun consume(token: String, owner: String, visible: List<Evaluation>, now: Long): Boolean {
        val offer = evaluation.offer
        if (consumed || token != this.token || owner != this.owner || now >= expiresAt ||
            offer.simulated || offer.platform != Platform.DIDI || evaluation.level == Level.UNKNOWN ||
            visible.count { it.offer.id == offer.id && it.offer.signature == offer.signature } != 1) return false
        consumed = true
        return true
    }
}

internal fun offerNotificationText(value: Evaluation): String {
    fun amount(number: java.math.BigDecimal?) = number?.money(value.offer.country)?.toPlainString() ?: "Sin datos"
    fun quantity(number: Double?) = number?.let { String.format(java.util.Locale.US, "%.1f", it) } ?: "Sin datos"
    return buildString {
        append("Pago: ${amount(value.offer.fare)} ${value.offer.country.currency}")
        append(" · ${quantity(value.offer.totalKm)} km")
        append(" · ${amount(value.offeredPerKm)}/km")
        if (value.offer.totalMinutes != null) {
            append(" · ${quantity(value.offer.totalMinutes)} min · ${amount(value.offeredPerHour)}/h")
        } else append(" · Tiempo no disponible")
        value.reasons.forEach { append(" · ${it.description}") }
    }
}

internal fun isAcceptReply(text: CharSequence?): Boolean =
    text?.toString()?.trim()?.lowercase(java.util.Locale.ROOT) in setOf("aceptar", "aceptar viaje", "aceptar oferta")

internal fun isDidiAcceptLabel(text: String, expected: Offer): Boolean {
    val match = Regex("^aceptar(?:\\s+(?:MX\\$|MXN\\s*\\$?|\\$)\\s*([0-9][0-9.,]*))?$", RegexOption.IGNORE_CASE).matchEntire(text.trim()) ?: return false
    val amount = match.groupValues[1]
    return amount.isEmpty() || OfferParser().parseAmount(amount, expected.country)?.compareTo(expected.fare) == 0
}

internal fun matchingOfferForAction(ticket: OfferActionTicket, visible: List<ScreenOffer>): ScreenOffer? =
    visible.singleOrNull { it.offer.signature == ticket.evaluation.offer.signature }
