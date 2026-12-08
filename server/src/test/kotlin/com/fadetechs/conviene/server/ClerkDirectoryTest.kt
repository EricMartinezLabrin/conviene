package com.fadetechs.conviene.server

import kotlinx.serialization.json.*
import kotlin.test.*

class ClerkDirectoryTest {
    @Test fun onlyPrimaryVerifiedEmailIsImportedAndNoClientMetadataGrantsCountryOrRole() {
        val user=Json.parseToJsonElement("""{"id":"user_example","first_name":"Ana","last_name":"Pérez","created_at":42,"primary_email_address_id":"mail2","email_addresses":[{"id":"mail1","email_address":"other@example.test","verification":{"status":"verified"}},{"id":"mail2","email_address":"primary@example.test","verification":{"status":"unverified"}}],"unsafe_metadata":{"country":"MX","role":"SUPERADMIN"}}""").jsonObject
        val value=parseClerkAccount(user)
        assertEquals("user_example",value.subject);assertEquals("Ana Pérez",value.name)
        assertEquals("",value.email);assertEquals(42L,value.createdAt)
        val verified=Json.parseToJsonElement(user.toString().replace("unverified","verified")).jsonObject
        assertEquals("primary@example.test",parseClerkAccount(verified).email)
    }
    @Test fun invalidSubjectsAreRejectedAndMissingNamesHaveADisplayFallback() {
        assertEquals("Cuenta de Conviene",parseClerkAccount(Json.parseToJsonElement("""{"id":"user_valid","created_at":1}""").jsonObject).name)
        assertFailsWith<IllegalArgumentException> {parseClerkAccount(Json.parseToJsonElement("""{"id":"../bad","created_at":1}""").jsonObject)}
    }
}
