package com.fadetechs.conviene.billing

import java.net.URI

private const val BILLING_ENDPOINT_ERROR = "Falta configurar una URL HTTPS válida para el servidor de suscripciones"

/** Validate the configured base before opening a purchase or sending its token. */
internal fun billingVerificationEndpoint(baseUrl: String): URI {
    val base = try {
        URI(baseUrl)
    } catch (_: java.net.URISyntaxException) {
        throw IllegalArgumentException(BILLING_ENDPOINT_ERROR)
    }
    require(base.scheme.equals("https", ignoreCase = true) && !base.host.isNullOrBlank() &&
        base.rawUserInfo == null && base.rawQuery == null && base.rawFragment == null &&
        (base.port == -1 || base.port in 1..65535)) { BILLING_ENDPOINT_ERROR }
    return URI(base.toASCIIString().trimEnd('/') + "/v1/purchases/verify")
}
