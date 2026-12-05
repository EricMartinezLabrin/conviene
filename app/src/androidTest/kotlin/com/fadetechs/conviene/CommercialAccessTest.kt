package com.fadetechs.conviene

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import com.fadetechs.conviene.core.*
import com.fadetechs.conviene.data.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.*

class CommercialAccessTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun accountGrantWorksWithoutPlayOrDebugAndRemainsIsolated() = runBlocking {
        val prefs = Preferences(ApplicationProvider.getApplicationContext())
        val now = System.currentTimeMillis()
        val grant = Entitlement(true,now+7*86_400_000L,now,"MANUAL_ACTIVE")
        try {
            prefs.bindAccount("instrumentation-commercial",false)
            prefs.setDevelopmentAccess(false)
            prefs.saveEntitlement(Entitlement(status="INACTIVE"))
            prefs.saveMarketConsent(ContributionConsent(false,null))
            prefs.saveManualAccess(grant,accountOwner("instrumentation-commercial"))
            assertTrue(prefs.entitlement.first().permitsAnalysis(now))
            assertFalse(prefs.marketConsent.first().enabled)
            compose.onNodeWithTag("nav_premium").performClick()
            compose.onNodeWithText("Acceso de tu cuenta activo hasta",substring=true).performScrollTo().assertIsDisplayed()
            compose.activityRule.scenario.recreate()
            assertEquals("MANUAL_ACTIVE",prefs.entitlement.first().status)
            prefs.saveEntitlement(Entitlement(status="INACTIVE"))
            assertTrue(prefs.entitlement.first().permitsAnalysis(System.currentTimeMillis()))
            prefs.bindAccount("instrumentation-other-commercial",false)
            prefs.setDevelopmentAccess(false)
            assertFalse(prefs.entitlement.first().permitsAnalysis(System.currentTimeMillis()))
            var rejected = false
            try { prefs.saveManualAccess(grant,accountOwner("instrumentation-commercial")) } catch(_:IllegalArgumentException) { rejected=true }
            assertTrue(rejected)
        } finally {
            prefs.bindAccount("instrumentation-commercial",false)
            prefs.saveManualAccess(Entitlement(),accountOwner("instrumentation-commercial"))
        }
    }
}
