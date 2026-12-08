package com.fadetechs.conviene

import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.android.billingclient.api.ProductDetails
import com.fadetechs.conviene.billing.Plan
import com.fadetechs.conviene.ui.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

class PremiumPlansUiTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    private fun fixture(id:String,price:String,micros:Long,period:String):Plan {
        // Pinned Billing 8 JSON fixture; no Google account, network request or purchase is involved.
        val json="""{"productId":"conviene_premium","type":"subs","title":"Conviene Premium","name":"Conviene Premium","description":"Fixture","subscriptionOfferDetails":[{"basePlanId":"$id","offerIdToken":"fixture-$id","pricingPhases":[{"formattedPrice":"$price","priceAmountMicros":$micros,"priceCurrencyCode":"MXN","billingPeriod":"$period","billingCycleCount":0,"recurrenceMode":1}],"offerTags":[]}]}"""
        val product=ProductDetails::class.java.getDeclaredConstructor(String::class.java).apply { isAccessible=true }.newInstance(json)
        return Plan(product,product.subscriptionOfferDetails!!.single())
    }
    @Test fun annualIsHighlightedPricesStayVisibleAndEachButtonSelectsItsOwnPlan() {
        require(android.os.Build.FINGERPRINT.contains("generic") || android.os.Build.MODEL.contains("sdk")) { "Use an isolated emulator" }
        val annual=fixture("annual","$1,000.00",1_000_000_000,"P1Y")
        val monthly=fixture("monthly","$100.00",100_000_000,"P1M")
        var selected=""
        compose.activityRule.scenario.onActivity { activity -> activity.setContent {
            ConvieneTheme {
                Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background,contentColor=MaterialTheme.colorScheme.onBackground) {
                Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
                    PageTitle("Conviene Premium","MÁS CLARIDAD EN CADA VIAJE",AppColors.pink)
                    PremiumPlanCard(annual,16,true) {selected=annual.offer.basePlanId}
                    PremiumPlanCard(monthly,null,true) {selected=monthly.offer.basePlanId}
                }
                }
            }
        } }
        compose.onNodeWithText("{ RECOMENDADO }").assertIsDisplayed()
        compose.onNodeWithText("$1,000.00",substring=false).assertIsDisplayed()
        compose.onNodeWithText("Ahorra 16% frente a 12 pagos mensuales").assertIsDisplayed()
        compose.onNodeWithTag("subscribe_annual").performScrollTo().performClick()
        assertEquals("annual",selected)
        val device=UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        device.takeScreenshot(File(compose.activity.getExternalFilesDir(null),"premium-plans-annual.png"))
        compose.onNodeWithTag("subscribe_monthly").performScrollTo().performClick()
        assertEquals("monthly",selected)
        device.takeScreenshot(File(compose.activity.getExternalFilesDir(null),"premium-plans-monthly.png"))
    }
}
