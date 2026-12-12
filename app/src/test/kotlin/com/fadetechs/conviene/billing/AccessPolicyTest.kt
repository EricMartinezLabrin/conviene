package com.fadetechs.conviene.billing

import com.fadetechs.conviene.core.Entitlement
import kotlin.test.*

class AccessPolicyTest {
    @Test fun manualDistributionIgnoresCachedPlayAndDevelopmentAccess() {
        val now = 1_000_000L
        val play = Entitlement(true, now + 30 * DEVELOPMENT_ACCESS_MS, now, "SUBSCRIPTION_STATE_ACTIVE")
        val manual = Entitlement(true, now + 7 * DEVELOPMENT_ACCESS_MS, now, "MANUAL_ACTIVE")
        assertEquals(manual, verifiedAccess(play, manual, now, directDistribution = true))
        val inactive = Entitlement(status = "MANUAL_INACTIVE")
        assertFalse(effectiveEntitlement(verifiedAccess(play, inactive, now, true), now + DEVELOPMENT_ACCESS_MS, now, false).permitsAnalysis(now))
        // Expiry and the existing 24-hour offline limit apply even if Play still has a grant.
        assertFalse(verifiedAccess(play, manual, now + DEVELOPMENT_ACCESS_MS, true).permitsAnalysis(now + DEVELOPMENT_ACCESS_MS))
        val expired = manual.copy(expiresAt = now)
        assertFalse(verifiedAccess(play, expired, now, true).permitsAnalysis(now))
        // Returning to the Play build preserves the original purchase cache.
        assertEquals(play, verifiedAccess(play, inactive, now))
    }
    @Test fun serverGrantedAccessWorksInReleaseAndSurvivesInactivePlay() {
        val now = 1_000_000L
        val manual = Entitlement(true,now+7*86_400_000L,now,"MANUAL_ACTIVE")
        assertEquals(manual,effectiveEntitlement(verifiedAccess(Entitlement(),manual,now),null,now,false))
        val play = Entitlement(true,now+30*86_400_000L,now,"SUBSCRIPTION_STATE_ACTIVE")
        assertEquals(play,verifiedAccess(play,manual,now))
        assertFalse(verifiedAccess(Entitlement(),manual,now+86_400_000L).permitsAnalysis(now+86_400_000L))
        assertEquals(play,verifiedAccess(play,manual.copy(active=false),now))
    }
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
