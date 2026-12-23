package com.fadetechs.conviene.server

import java.util.UUID
import kotlin.test.*

class PushNotificationsTest {
    @Test fun providerErrorsDistinguishInvalidTokensRetriesAndPermanentFailures() {
        assertEquals(PushResult.ACCEPTED,pushResult(200,"{}"))
        assertEquals(PushResult.INVALID_TOKEN,pushResult(404,"""{"error":{"details":[{"errorCode":"UNREGISTERED"}]}}"""))
        assertEquals(PushResult.FAILED,pushResult(400,"""{"error":{"details":[{"errorCode":"INVALID_ARGUMENT"}]}}"""))
        assertEquals(PushResult.FAILED,pushResult(403,"{}"))
        assertEquals(PushResult.RETRY,pushResult(429,"{}"))
        assertEquals(PushResult.RETRY,pushResult(503,"unavailable"))
    }
    @Test fun draftsAreBoundedAndTargetsUseNormalizedEmail() {
        val draft=NotificationDraft(UUID.randomUUID().toString()," Aviso "," Mensaje ","USER@EXAMPLE.TEST").normalized()
        assertEquals("Aviso",draft.title);assertEquals("user@example.test",draft.email)
        assertFailsWith<IllegalArgumentException> {draft.copy(title="x".repeat(81)).normalized()}
        assertFailsWith<IllegalArgumentException> {draft.copy(body=" ").normalized()}
        assertFailsWith<IllegalArgumentException> {draft.copy(title="Aviso\nOtro").normalized()}
        assertFailsWith<IllegalArgumentException> {draft.copy(email="invalid").normalized()}
    }
}
