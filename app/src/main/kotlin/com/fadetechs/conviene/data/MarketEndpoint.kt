package com.fadetechs.conviene.data

import java.net.URI

/** Release always requires HTTPS. Debug can reach a PC/emulator on a private development network. */
internal fun marketEndpoint(value: String, debugBuild: Boolean): URI {
    val uri = runCatching { URI(value) }.getOrNull()
        ?: throw IllegalArgumentException("Revisa la dirección del servidor de Conviene")
    val host = uri.host?.lowercase().orEmpty()
    val parts = host.split('.').map { part -> part.toIntOrNull()?.takeIf { it.toString() == part } }
    val privateV4 = parts.size == 4 && parts.all { it != null && it in 0..255 } &&
        (parts[0] == 10 || parts[0] == 127 || parts[0] == 192 && parts[1] == 168 || parts[0] == 172 && parts[1]!! in 16..31)
    val localHttp = debugBuild && uri.scheme == "http" && (host == "localhost" || privateV4)
    require(host.isNotBlank() && (uri.scheme == "https" || localHttp) && uri.userInfo == null &&
        uri.query == null && uri.fragment == null && (uri.port == -1 || uri.port in 1..65535)) {
        "Configura HTTPS o, en debug, la IP privada de tu PC con http://IP:8080"
    }
    return uri
}
