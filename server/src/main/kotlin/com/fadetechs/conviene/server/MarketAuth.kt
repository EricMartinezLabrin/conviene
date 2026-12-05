package com.fadetechs.conviene.server

import com.auth0.jwk.JwkProviderBuilder
import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import com.auth0.jwt.interfaces.RSAKeyProvider
import java.net.URI
import java.security.interfaces.RSAPrivateKey
import java.security.interfaces.RSAPublicKey
import java.util.concurrent.TimeUnit
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

class MarketFailure(val status: Int, val code: String) : RuntimeException(code)
data class MarketPrincipal(val subject: String, val role: String)

/** Accounts are authorized independently of Google Play purchases. No client-supplied roles. */
class MarketAuth(issuer: String, private val audience: String?, private val parties: Set<String>,
    private val admins: Set<String>, private val viewers: Set<String>) {
    private val uri = URI(issuer).also { require(it.scheme == "https" && it.host != null && it.userInfo == null && it.query == null) }
    private val keys = JwkProviderBuilder(URI(uri.toString().trimEnd('/') + "/.well-known/jwks.json").toURL())
        .cached(10, 1, TimeUnit.HOURS).rateLimited(10, 1, TimeUnit.MINUTES)
        .timeouts(3000, 3000).build()
    private val algorithm = Algorithm.RSA256(object : RSAKeyProvider {
        override fun getPublicKeyById(keyId: String?): RSAPublicKey {
            require(!keyId.isNullOrBlank() && keyId.length <= 200)
            return keys.get(keyId).publicKey as RSAPublicKey
        }
        override fun getPrivateKey(): RSAPrivateKey? = null
        override fun getPrivateKeyId(): String? = null
    })
    fun authenticate(header: String?): MarketPrincipal {
        val token = header?.takeIf { it.startsWith("Bearer ") && it.length <= 16384 }?.removePrefix("Bearer ")
            ?: throw MarketFailure(401, "AUTH_REQUIRED")
        return try {
            verifyMarketSession(token,algorithm,uri.toString(),audience,parties,admins,viewers)
        } catch (_: Exception) { throw MarketFailure(401, "INVALID_SESSION") }
    }
}
internal fun verifyMarketSession(token:String,algorithm:Algorithm,issuer:String,audience:String?,parties:Set<String>,admins:Set<String>,viewers:Set<String>):MarketPrincipal {
    val verification=JWT.require(algorithm).withIssuer(issuer).acceptLeeway(5)
    if(!audience.isNullOrBlank())verification.withAudience(audience)
    val decoded=verification.build().verify(token)
    require(decoded.expiresAt!=null && !decoded.subject.isNullOrBlank() && decoded.subject.length<=200)
    val party=decoded.getClaim("azp").asString()
    require(party==null || party in parties)
    return MarketPrincipal(decoded.subject,when(decoded.subject){in admins->"admin";in viewers->"viewer";else->"driver"})
}
class ContributorIds(secret: String) {
    private val bytes = secret.toByteArray().also { require(it.size >= 32) { "MARKET_HMAC_SECRET must contain at least 32 bytes" } }
    fun of(subject: String): String = Mac.getInstance("HmacSHA256").run {
        init(SecretKeySpec(bytes, "HmacSHA256")); doFinal(subject.toByteArray()).joinToString("") { "%02x".format(it) }
    }
}
