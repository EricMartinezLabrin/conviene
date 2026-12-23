package com.fadetechs.conviene.service

import kotlin.test.*

class AccountNotificationTest {
    private val message=mapOf("id" to "e2e19c9c-210a-40b4-b74a-1ed5b0df0809","account" to "current-owner","title" to "Conviene","body" to "Tu cuenta está lista")
    @Test fun notificationsOnlyReachTheSignedInAccount() {
        assertEquals("Conviene",accountNotification(message,"current-owner")?.title)
        assertNull(accountNotification(message,"another-owner"))
        assertNull(accountNotification(message,"legacy"))
    }
    @Test fun invalidMessagesDoNotProduceNotifications() {
        assertNull(accountNotification(message-"id","current-owner"))
        assertNull(accountNotification(message+("id" to "invalid"),"current-owner"))
        assertNull(accountNotification(message+("body" to "x".repeat(501)),"current-owner"))
        assertNull(accountNotification(message+("title" to ""),"current-owner"))
    }
}
