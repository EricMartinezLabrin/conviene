package com.fadetechs.conviene.core

private val rejectionLabels = setOf("x", "×", "✕", "✖", "cerrar", "rechazar", "rechazar oferta", "rechazar viaje", "no aceptar", "omitir", "descartar", "close", "dismiss", "reject", "decline")
private val rejectionId = Regex("(?:^|[/_:.-])(?:close|dismiss|reject|decline|cerrar|rechazar)(?:$|[/_:.-])", RegexOption.IGNORE_CASE)

/** Screen-only evidence. A missing close/reject control is not a safe empty area. */
fun isOfferRejection(text: String, viewId: String? = null) = text.trim().lowercase(java.util.Locale.ROOT) in rejectionLabels || rejectionId.containsMatchIn(viewId.orEmpty())
fun rejectionControlBounds(nodes: List<ScreenText>): List<ScreenBounds> = nodes.filter { isOfferRejection(it.text, it.viewId) }
    .mapNotNull { it.interactionBounds ?: it.bounds }.distinct()

/** Find the nearest fitting rectangle without touching any protected control/card. */
fun safeOverlayBounds(screen: ScreenBounds, width: Int, height: Int, preferred: ScreenBounds,
                      protected: List<ScreenBounds>, margin: Int): ScreenBounds? {
    if (width <= 0 || height <= 0 || width > screen.width || height > screen.height) return null
    val blocked = protected.map { ScreenBounds(it.left - margin, it.top - margin, it.right + margin, it.bottom + margin) }
    val xs = (listOf(preferred.left, screen.left, screen.right - width) + blocked.flatMap { listOf(it.left - width, it.right) })
        .map { it.coerceIn(screen.left, screen.right - width) }.distinct()
    val ys = (listOf(preferred.top, screen.top, screen.bottom - height) + blocked.flatMap { listOf(it.top - height, it.bottom) })
        .map { it.coerceIn(screen.top, screen.bottom - height) }.distinct()
    return xs.flatMap { x -> ys.map { y -> ScreenBounds(x, y, x + width, y + height) } }
        .filter { candidate -> blocked.none(candidate::intersects) }
        .minByOrNull { kotlin.math.abs(it.left.toLong() - preferred.left) + kotlin.math.abs(it.top.toLong() - preferred.top) }
}
