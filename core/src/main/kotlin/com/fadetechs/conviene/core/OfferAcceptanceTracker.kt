package com.fadetechs.conviene.core

private val acceptanceAction = Regex(
    "^(?:aceptar|confirmar|accept)(?:\\s+(?:viaje|solicitud|trip|ride))?(?:\\s+(?:por\\s+)?\\$\\s*[0-9.,]+)?$",
    RegexOption.IGNORE_CASE
)

/** Only explicit acceptance controls; never infer a trip from a disappearing offer. */
fun offerAcceptanceText(values: Iterable<String>): String? = values.map { it.trim().replace(Regex("\\s+"), " ") }
    .firstOrNull { acceptanceAction.matches(it) }

data class ObservedAcceptance(val owner: String, val evaluation: Evaluation, val observedAt: Long)

/** Keep the last visible cards briefly: a window transition can precede its click event. */
class OfferAcceptanceTracker {
    private var owner: String? = null
    private var values = emptyList<ScreenEvaluation>()
    private var observedAt = 0L
    private val parser = OfferParser()

    fun observe(owner: String, values: List<ScreenEvaluation>, now: Long) {
        this.owner = owner
        this.values = values.filterNot { it.evaluation.offer.simulated }
        observedAt = now
    }

    fun capture(platform: Platform, click: ScreenBounds?, text: String, now: Long): ObservedAcceptance? {
        val owner = owner ?: return null
        if(now - observedAt !in 0..5_000 || offerAcceptanceText(listOf(text)) == null) return null
        val candidates = values.filter { it.evaluation.offer.platform == platform }
        val country = candidates.firstOrNull()?.evaluation?.offer?.country ?: return null
        val rawFare = Regex("\\$\\s*([0-9.,]+)").find(text)?.groupValues?.get(1)
        val fare = rawFare?.let { parser.parseAmount(it, country) }
        if(rawFare != null && fare == null) return null
        val evaluation = acceptedEvaluation(candidates, click, fare) ?: return null
        return ObservedAcceptance(owner, evaluation, observedAt)
    }

    fun clear() { owner = null; values = emptyList(); observedAt = 0L }
}
