package com.fadetechs.conviene

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import com.fadetechs.conviene.billing.effectiveEntitlement
import com.fadetechs.conviene.core.*
import com.fadetechs.conviene.data.Preferences
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.*
import org.junit.Assume.assumeFalse

class DevelopmentModeTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()

    @Before fun setup()=runBlocking {
        val prefs=Preferences(ApplicationProvider.getApplicationContext())
        prefs.bindAccount("instrumentation-driver",false)
        prefs.setDevelopmentAccess(false)
        prefs.saveMarketConsent(ContributionConsent(false,null))
    }

    @Test fun premiumCanBeActivatedWithoutGoogleAndDoesNotEnableContribution() {
        assumeFalse(BuildConfig.PLAY_BILLING_ENABLED)
        assertTrue(android.security.NetworkSecurityPolicy.getInstance().isCleartextTrafficPermitted("192.168.1.4"))
        compose.onNodeWithTag("nav_premium").performClick()
        compose.onNodeWithText("Google Play deshabilitado. Puedes probar todas las funciones con datos reales, sin realizar compras.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("dev_premium").performScrollTo().performClick()
        val prefs=Preferences(ApplicationProvider.getApplicationContext())
        compose.waitUntil(5000) {runBlocking {prefs.entitlement.first().status=="DEVELOPMENT"}}
        val entitlement=runBlocking {prefs.entitlement.first()}
        assertTrue(entitlement.permitsAnalysis(System.currentTimeMillis()))
        assertFalse(runBlocking {prefs.marketConsent.first().enabled})
        assertFalse(effectiveEntitlement(Entitlement(),entitlement.expiresAt,System.currentTimeMillis(),false).active)
        compose.onNodeWithTag("dev_premium").performScrollTo().performClick()
        compose.waitUntil(5000) {runBlocking {prefs.entitlement.first().status!="DEVELOPMENT"}}
    }
}
