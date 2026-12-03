package com.fadetechs.conviene.server

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPrivateKey
import java.security.interfaces.RSAPublicKey
import java.util.Date
import kotlin.test.*

class MarketAuthTest {
    private val keys=KeyPairGenerator.getInstance("RSA").apply {initialize(2048)}.generateKeyPair()
    private val algorithm=Algorithm.RSA256(keys.public as RSAPublicKey,keys.private as RSAPrivateKey)
    private fun token(subject:String="driver",issuer:String="https://clerk.example.com",audience:String="conviene",party:String="https://admin.example.com",expiry:Long=System.currentTimeMillis()+60000)=JWT.create()
        .withSubject(subject).withIssuer(issuer).withAudience(audience).withClaim("azp",party).withClaim("role","admin").withExpiresAt(Date(expiry)).sign(algorithm)
    private fun verify(token:String)=verifyMarketSession(token,Algorithm.RSA256(keys.public as RSAPublicKey,null),"https://clerk.example.com","conviene",setOf("https://admin.example.com"),setOf("real-admin"),setOf("reader"))
    @Test fun rolesComeOnlyFromServerConfiguration() {
        assertEquals("driver",verify(token()).role)
        assertEquals("admin",verify(token("real-admin")).role)
        assertEquals("viewer",verify(token("reader")).role)
    }
    @Test fun expiredWrongIssuerAudienceAndOriginAreRejected() {
        assertFails {verify(token(expiry=System.currentTimeMillis()-60000))}
        assertFails {verify(token(issuer="https://other.example.com"))}
        assertFails {verify(token(audience="other"))}
        assertFails {verify(token(party="https://attacker.example.com"))}
        assertFails {verify(JWT.create().withSubject("driver").withIssuer("https://clerk.example.com").withAudience("conviene").sign(algorithm))}
        assertFails {verify(JWT.create().withSubject("driver").withIssuer("https://clerk.example.com").withExpiresAt(Date(System.currentTimeMillis()+60000)).sign(Algorithm.HMAC256("invalid")))}
    }
}
