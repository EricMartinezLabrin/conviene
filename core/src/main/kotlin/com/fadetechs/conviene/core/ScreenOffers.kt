package com.fadetechs.conviene.core

/** Ephemeral display coordinates. Never stored with financial records or sent to a server. */
data class ScreenBounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top
    val centerY get() = top + height / 2
    fun intersects(other: ScreenBounds) = left < other.right && right > other.left && top < other.bottom && bottom > other.top
    fun contains(x: Int, y: Int) = x in left until right && y in top until bottom
}

data class ScreenOffer(val offer: Offer, val cardBounds: ScreenBounds? = null)
data class ScreenEvaluation(val evaluation: Evaluation, val cardBounds: ScreenBounds? = null)

/** Match each visible card once, including duplicate prices and cards moving after a scroll. */
class ScreenOfferTracker {
    private var previous = emptyList<ScreenOffer>()
    fun clear() { previous = emptyList() }
    fun update(current: List<ScreenOffer>): List<ScreenOffer> {
        val matches = mutableMapOf<Int, Int>()
        val used = mutableSetOf<Int>()
        fun match(index: Int, predicate: (Offer, Offer) -> Boolean) {
            val item = current[index]
            val candidates = previous.indices.filter { it !in used && predicate(previous[it].offer, item.offer) }
            val best = candidates.minByOrNull { old -> kotlin.math.abs((previous[old].cardBounds?.centerY ?: 0) - (item.cardBounds?.centerY ?: 0)) }
            if(best != null) { matches[index] = best; used += best }
        }
        current.indices.forEach { index -> match(index) { old, new -> old.signature == new.signature } }
        current.indices.filterNot { it in matches }.forEach { index ->
            match(index) { old, new -> old.platform == new.platform && old.country == new.country &&
                old.pickupKm == new.pickupKm && old.tripKm == new.tripKm && old.pickupMinutes == new.pickupMinutes && old.tripMinutes == new.tripMinutes &&
                (old.paymentMethod == new.paymentMethod || old.paymentMethod == PaymentMethod.UNKNOWN || new.paymentMethod == PaymentMethod.UNKNOWN) &&
                (old.serviceType == new.serviceType || old.serviceType == ServiceType.UNKNOWN || new.serviceType == ServiceType.UNKNOWN) }
        }
        return current.mapIndexed { index, item ->
            matches[index]?.let { old -> item.copy(offer = item.offer.copy(id = previous[old].offer.id, timestamp = previous[old].offer.timestamp)) } ?: item
        }.also { previous = it }
    }
}

/** A click in a list must identify one card, not whichever offer was processed last. */
fun acceptedEvaluation(values: List<ScreenEvaluation>, click: ScreenBounds?, fare: java.math.BigDecimal?): Evaluation? {
    val matching = if(click == null) values.takeIf { it.size == 1 }.orEmpty() else values.filter { value ->
        value.cardBounds?.contains(click.left + click.width / 2, click.centerY) ?: (values.size == 1)
    }
    return matching.singleOrNull()?.evaluation?.takeIf { fare == null || it.offer.fare.compareTo(fare) == 0 }
}
