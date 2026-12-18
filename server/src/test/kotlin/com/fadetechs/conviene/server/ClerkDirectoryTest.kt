package com.fadetechs.conviene.server

import kotlinx.serialization.json.*
import kotlin.test.*

class ClerkDirectoryTest {
    @Test fun invitationReferenceIsReadOnlyFromServerControlledMetadataAndKeepsVerifiedAddresses() {
        val user=Json.parseToJsonElement("""{"id":"user_invited","created_at":1,"public_metadata":{"conviene_invitation_id":"trusted-reference"},"unsafe_metadata":{"conviene_invitation_id":"attacker-reference","role":"SUPERADMIN"},"email_addresses":[{"id":"mail","email_address":"invited@example.test","verification":{"status":"verified"}}]}""").jsonObject
        assertEquals("trusted-reference",parseClerkAccount(user).invitationId)
        assertEquals(listOf("invited@example.test"),parseClerkAccount(user).verifiedEmails)
        assertNull(parseClerkAccount(JsonObject(user-"public_metadata")).invitationId)
    }
    @Test fun onlyPrimaryVerifiedEmailIsImportedAndNoClientMetadataGrantsCountryOrRole() {
        val user=Json.parseToJsonElement("""{"id":"user_example","first_name":"Ana","last_name":"Pérez","created_at":42,"primary_email_address_id":"mail2","email_addresses":[{"id":"mail1","email_address":"other@example.test","verification":{"status":"verified"}},{"id":"mail2","email_address":"primary@example.test","verification":{"status":"unverified"}}],"unsafe_metadata":{"country":"MX","role":"SUPERADMIN"}}""").jsonObject
        val value=parseClerkAccount(user)
        assertEquals("user_example",value.subject);assertEquals("Ana Pérez",value.name)
        assertEquals("",value.email);assertEquals(42L,value.createdAt)
        assertEquals("primary@example.test",value.displayEmail)
        val verified=Json.parseToJsonElement(user.toString().replace("unverified","verified")).jsonObject
        assertEquals("primary@example.test",parseClerkAccount(verified).email)
    }
    @Test fun invalidSubjectsAreRejectedAndMissingNamesHaveADisplayFallback() {
        assertEquals("Cuenta de Conviene",parseClerkAccount(Json.parseToJsonElement("""{"id":"user_valid","created_at":1}""").jsonObject).name)
        assertFailsWith<IllegalArgumentException> {parseClerkAccount(Json.parseToJsonElement("""{"id":"../bad","created_at":1}""").jsonObject)}
    }
    @Test fun nullableVerificationDoesNotBlockValidProfilesOrTrustUnverifiedEmails() {
        val primaryNull = Json.parseToJsonElement("""{"id":"user_nullable","first_name":"Cuenta real","created_at":42,"primary_email_address_id":"primary","email_addresses":[{"id":"primary","email_address":"unverified@example.test","verification":null},{"id":"secondary","email_address":"verified@example.test","verification":{"status":"verified"}}]}""").jsonObject
        val value = parseClerkAccount(primaryNull)
        assertEquals("Cuenta real",value.name)
        assertEquals("",value.email)
        assertEquals("unverified@example.test",value.displayEmail)
        assertEquals(listOf("verified@example.test"),value.verifiedEmails)
        val primaryVerified = JsonObject(primaryNull + ("primary_email_address_id" to JsonPrimitive("secondary")))
        assertEquals("verified@example.test",parseClerkAccount(primaryVerified).email)
    }
    @Test fun unverifiedPrimaryProvidesDisplayNameWithoutBecomingVerifiedIdentity() {
        val value = parseClerkAccount(Json.parseToJsonElement("""{"id":"user_display","created_at":1,"primary_email_address_id":"mail","email_addresses":[{"id":"mail","email_address":"persona@example.test","verification":null}]}""").jsonObject)
        assertEquals("persona",value.name)
        assertEquals("persona@example.test",value.displayEmail)
        assertEquals("",value.email)
        assertTrue(value.verifiedEmails.isEmpty())
    }
    @Test fun malformedFieldsAreIdentifiedWithoutIncludingTheirValues() {
        for ((body,field) in listOf(
            """{"id":"invalid-private-value","created_at":1}""" to "id",
            """{"id":"user_valid","created_at":"private-invalid-date"}""" to "created_at",
            """{"id":"user_valid","created_at":1,"email_addresses":[{"verification":"private-invalid-verification"}]}""" to "email_addresses.verification"
        )) {
            val failure = assertFailsWith<DirectoryProfileFailure> { parseClerkAccount(Json.parseToJsonElement(body).jsonObject) }
            assertEquals(field,failure.field)
            assertFalse(failure.message.orEmpty().contains("private"))
            assertNull(failure.cause)
        }
    }
}
