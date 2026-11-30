package com.fadetechs.conviene.billing

import kotlin.test.*

class BillingEndpointTest {
    @Test fun rejectsMissingMalformedAndNonHttpsBases() {
        for (base in listOf("", " ", "not a URL", "https://", "https:///missing-host", "http://api.example.com", "ftp://api.example.com", "//api.example.com")) {
            val error = assertFailsWith<IllegalArgumentException>(base) { billingVerificationEndpoint(base) }
            assertEquals("Falta configurar una URL HTTPS válida para el servidor de suscripciones", error.message)
        }
    }

    @Test fun rejectsCredentialsQueryAndFragmentBeforeSendingPurchaseTokens() {
        for (base in listOf("https://user:password@api.example.com", "https://@api.example.com", "https://api.example.com?key=value", "https://api.example.com?", "https://api.example.com#section", "https://api.example.com#")) {
            assertFailsWith<IllegalArgumentException>(base) { billingVerificationEndpoint(base) }
        }
    }

    @Test fun preservesHttpsPortAndPathPrefix() {
        assertEquals("https://api.example.com/v1/purchases/verify", billingVerificationEndpoint("https://api.example.com").toString())
        assertEquals("https://api.example.com:8443/conviene/api/v1/purchases/verify", billingVerificationEndpoint("https://api.example.com:8443/conviene/api/").toString())
    }

    @Test fun rejectsInvalidPorts() {
        for (base in listOf("https://api.example.com:0", "https://api.example.com:65536", "https://api.example.com:invalid")) {
            assertFailsWith<IllegalArgumentException>(base) { billingVerificationEndpoint(base) }
        }
    }
}
