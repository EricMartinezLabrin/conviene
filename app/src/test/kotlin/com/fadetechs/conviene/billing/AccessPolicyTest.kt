package com.fadetechs.conviene.billing

import com.fadetechs.conviene.core.Entitlement
import kotlin.test.*

class AccessPolicyTest {
    private val now = 1_000_000L
    private val until = now + DEVELOPMENT_ACCESS_MS
    @Test fun debugCanUseLocalAccessWithoutPurchase() {
        val result = effectiveEntitlement(Entitlement(), until, now, true)
        assertEquals("DEVELOPMENT", result.status)
        assertTrue(result.permitsAnalysis(now))
    }
    @Test fun releaseIgnoresDebugGrantEvenWhenPersisted() {
        val verified = Entitlement(status = "INACTIVE")
        assertEquals(verified, effectiveEntitlement(verified, until, now, false))
    }
    @Test fun expiryAndClockRollbackDoNotGrantAccess() {
        assertFalse(effectiveEntitlement(Entitlement(), until, until, true).active)
        assertFalse(effectiveEntitlement(Entitlement(), until, now - 1, true).active)
    }
    @Test fun disablingRestoresRealPurchaseAndDoesNotFabricateOne() {
        val verified = Entitlement(true, until + 1000, now, "SUBSCRIPTION_STATE_ACTIVE")
        assertEquals(verified, effectiveEntitlement(verified, null, now, true))
        assertEquals(verified, effectiveEntitlement(verified, until, now, false))
    }
}
