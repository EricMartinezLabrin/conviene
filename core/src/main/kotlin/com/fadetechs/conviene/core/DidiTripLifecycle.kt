package com.fadetechs.conviene.core

import java.math.BigDecimal
import java.text.Normalizer
import java.util.Locale

enum class DidiTripStage { PICKUP, WAITING, PIN, IN_PROGRESS, CASH_REVIEW, CASH_CONFIRMATION, CARD_FINISH, RATING }
data class DidiTripScreen(val stage: DidiTripStage, val cashToCollect: BigDecimal? = null, val driverIncome: BigDecimal? = null)

/** Parses only ride-flow labels, never passenger names, addresses or the PIN. */
object DidiTripLifecycle {
    private fun normalized(text: String) = Normalizer.normalize(text, Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT).replace(Regex("\\s+"), " ").trim()
    private val price = Regex("\\$\\s*([0-9][0-9.,]*)")
    private val amountOnly = Regex("^\\s*\\$\\s*[0-9][0-9.,]*\\s*[⌃⌄^v]?\\s*$")

    private fun amount(nodes: List<ScreenText>, label: String, country: Country): BigDecimal? {
        val candidates = mutableListOf<BigDecimal>()
        val parser = OfferParser()
        // ML Kit reports the confirmation sentence as two/three separate visual lines.
        val wrappedLabels = nodes.mapNotNull { first ->
            var phrase = normalized(first.text)
            var bounds = first.bounds ?: return@mapNotNull null
            if(phrase.isBlank() || phrase == label || !label.startsWith(phrase)) return@mapNotNull null
            repeat(3) {
                val next = nodes.filter { candidate ->
                    val rect = candidate.bounds
                    rect != null && rect.top >= bounds.bottom && rect.top - bounds.bottom <= bounds.height * 2 &&
                        label.startsWith("$phrase ${normalized(candidate.text)}")
                }.minByOrNull { it.top } ?: return@repeat
                phrase += " ${normalized(next.text)}"
                val rect = next.bounds!!
                bounds = ScreenBounds(minOf(bounds.left, rect.left), bounds.top, maxOf(bounds.right, rect.right), rect.bottom)
            }
            if(phrase == label) ScreenText(phrase, bounds.top, bounds.left, right = bounds.right, bottom = bounds.bottom) else null
        }
        (nodes + wrappedLabels).forEach { node ->
            val text = normalized(node.text)
            val index = text.indexOf(label)
            if(index < 0) return@forEach
            // A parent node may contain the whole screen: take only an amount directly after this label.
            val suffix = text.substring(index + label.length).trimStart()
            price.find(suffix)?.takeIf { it.range.first == 0 }?.groupValues?.get(1)
                ?.let { parser.parseAmount(it, country) }?.let(candidates::add)
            if(suffix.isNotEmpty()) return@forEach
            val anchor = node.bounds ?: return@forEach
            val prices = nodes.filter { amountOnly.matches(it.text) && it.bounds != null }
            val sameRow = prices.filter { other ->
                val bounds = other.bounds!!
                bounds.left >= anchor.right && bounds.top < anchor.bottom && bounds.bottom > anchor.top
            }
            val nearby = if(sameRow.isNotEmpty()) sameRow else prices.filter { other ->
                val bounds = other.bounds!!
                bounds.top >= anchor.bottom && bounds.top - anchor.bottom <= anchor.height * 3
            }.let { below -> below.minByOrNull { it.top }?.let { listOf(it) }.orEmpty() }
            nearby.forEach { other -> price.find(other.text)?.groupValues?.get(1)
                ?.let { parser.parseAmount(it, country) }?.let(candidates::add) }
        }
        return candidates.map { it.stripTrailingZeros() }.distinct().singleOrNull()?.takeIf { it.signum() > 0 }?.money(country)
    }

    fun read(nodes: List<ScreenText>, country: Country): DidiTripScreen? {
        val text = normalized(nodes.joinToString("\n") { it.text })
        fun has(label: String) = text.contains(label)
        return when {
            has("como estuvo tu viaje con") && (has("tus comentarios ayudaran") || has("calificacion anonima")) -> DidiTripScreen(DidiTripStage.RATING)
            has("confirma que el monto en efectivo que recibiste es de") && has("confirmar") ->
                DidiTripScreen(DidiTripStage.CASH_CONFIRMATION, amount(nodes, "confirma que el monto en efectivo que recibiste es de", country))
            has("recibir del pasajero") && has("tus ganancias") && has("pago recibido") && has("recibiste el pago de este viaje") ->
                DidiTripScreen(DidiTripStage.CASH_REVIEW, amount(nodes, "recibir del pasajero", country), amount(nodes, "tus ganancias", country))
            has("pago con tarjeta") && has("finalizar viaje") -> DidiTripScreen(DidiTripStage.CARD_FINISH)
            has("pago en efectivo") && has("recibir efectivo") -> DidiTripScreen(DidiTripStage.IN_PROGRESS)
            has("el viaje se grabara automaticamente al iniciar") && (has("vamos") || Regex("\\bmin\\b.*\\bkm\\b").containsMatchIn(text)) -> DidiTripScreen(DidiTripStage.IN_PROGRESS)
            has("ingresa el pin de") && has("codigo pin") -> DidiTripScreen(DidiTripStage.PIN)
            has("esperando al pasajero") && has("iniciar viaje con pin") -> DidiTripScreen(DidiTripStage.WAITING)
            has("llegue por el pasajero") && (has("pago en efectivo") || has("pago con tarjeta") || has("llegada estimada")) -> DidiTripScreen(DidiTripStage.PICKUP)
            else -> null
        }
    }

    /** A payment prompt is not completed income. Completion requires the subsequent rating screen. */
    fun advance(trip: Trip, screen: DidiTripScreen, now: Long): Trip {
        val tracking = trip.automaticTracking ?: return trip
        if(trip.evaluation.offer.platform != Platform.DIDI || trip.evaluation.offer.simulated ||
            trip.status !in setOf(TripStatus.PENDING, TripStatus.ACTIVE) || now < tracking.acceptedAt) return trip
        fun withoutSettlementProof() = tracking.copy(cashToCollect = null, driverIncome = null,
            settlementObservedAt = null, confirmationObservedAt = null, cardFinishObservedAt = null, cardCompletedAt = null)
        return when(screen.stage) {
            // A route can first be observed near the destination; its actual start time is unknown.
            DidiTripStage.IN_PROGRESS -> trip.copy(status = TripStatus.ACTIVE, automaticTracking = withoutSettlementProof())
            DidiTripStage.CARD_FINISH -> {
                val shown = tracking.cardFinishObservedAt?.takeIf { now - it in 0..10_000 } ?: now
                trip.copy(status = TripStatus.ACTIVE, automaticTracking = withoutSettlementProof().copy(cardFinishObservedAt = shown))
            }
            DidiTripStage.CASH_REVIEW -> {
                if(screen.cashToCollect == null) return trip.copy(automaticTracking = withoutSettlementProof())
                val unchanged = tracking.cashToCollect?.compareTo(screen.cashToCollect) == 0 &&
                    tracking.driverIncome?.compareTo(screen.driverIncome) == 0 && tracking.confirmationObservedAt == null && tracking.cardFinishObservedAt == null
                if(unchanged && tracking.settlementObservedAt?.let { now - it in 0..10_000 } == true) trip else trip.copy(automaticTracking = tracking.copy(cashToCollect = screen.cashToCollect,
                    driverIncome = screen.driverIncome, settlementObservedAt = now, confirmationObservedAt = null, cardFinishObservedAt = null, cardCompletedAt = null))
            }
            DidiTripStage.CASH_CONFIRMATION -> {
                val reviewAt = tracking.settlementObservedAt ?: return trip
                if(now - reviewAt !in 0..120_000 || screen.cashToCollect == null ||
                    tracking.cashToCollect?.compareTo(screen.cashToCollect) != 0)
                    return trip.copy(automaticTracking = tracking.copy(confirmationObservedAt = null, cardFinishObservedAt = null, cardCompletedAt = null))
                if(tracking.confirmationObservedAt?.let { now - it in 0..10_000 } == true) trip else trip.copy(automaticTracking = tracking.copy(confirmationObservedAt = now))
            }
            DidiTripStage.RATING -> {
                val cardShownAt = tracking.cardFinishObservedAt
                if(cardShownAt != null && now - cardShownAt in 0..120_000) return trip.copy(status = TripStatus.COMPLETED,
                    finalIncome = trip.evaluation.offer.fare, finishedAt = now, automaticTracking = tracking.copy(cardCompletedAt = now))
                val confirmedAt = tracking.confirmationObservedAt ?: return trip
                if(now - confirmedAt !in 0..120_000) return trip
                trip.copy(status = TripStatus.COMPLETED, finalIncome = trip.evaluation.offer.fare, finishedAt = now)
            }
            else -> trip.copy(automaticTracking = withoutSettlementProof())
        }
    }
}
