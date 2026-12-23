package com.fadetechs.conviene.billing

import com.fadetechs.conviene.core.Entitlement
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CancellationException
import kotlin.test.*

class AnalysisAccessTest {
    private val now=1_000_000_000L
    private val manual=Entitlement(true,now+90*86_400_000L,now,"MANUAL_ACTIVE")

    @Test fun playRecognizesNewAdminDaysBeforeOfferingPurchase() = runBlocking {
        var cached=Entitlement(status="INACTIVE")
        var lookups=0
        val result=checkAnalysisAccess({cached},{lookups++;cached=verifiedAccess(Entitlement(),manual,now);true},{now})
        assertEquals(AnalysisAccess.ACTIVE,result)
        assertEquals(1,lookups)
    }

    @Test fun staleVerificationRefreshesWithoutLosingTheNinetyDayGrant() = runBlocking {
        var cached=manual.copy(verifiedAt=now-86_400_000L)
        assertFalse(cached.permitsAnalysis(now))
        assertEquals(AnalysisAccess.ACTIVE,checkAnalysisAccess({cached},{cached=manual;true},{now}))
    }

    @Test fun networkFailureIsNotEvidenceThatCustomerMustPurchase() = runBlocking {
        assertEquals(AnalysisAccess.UNAVAILABLE,checkAnalysisAccess({Entitlement()},{false},{now}))
        assertEquals(AnalysisAccess.INACTIVE,checkAnalysisAccess({Entitlement(status="MANUAL_INACTIVE")},{true},{now}))
    }

    @Test fun currentManualOrPlayGrantWorksOfflineWithoutRefresh() = runBlocking {
        for(grant in listOf(manual,manual.copy(status="SUBSCRIPTION_STATE_ACTIVE"))) {
            assertEquals(AnalysisAccess.ACTIVE,checkAnalysisAccess({grant},{error("Must use valid cached grant")},{now}))
        }
    }

    @Test fun cancellationCannotOpenPurchase(): Unit = runBlocking {
        assertFailsWith<CancellationException> {
            checkAnalysisAccess({Entitlement()},{throw CancellationException()},{now})
        }
    }
}
