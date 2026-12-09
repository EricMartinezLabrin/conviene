package com.fadetechs.conviene

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.fadetechs.conviene.core.*
import com.fadetechs.conviene.data.*
import com.fadetechs.conviene.ui.AppViewModel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.Before
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.*
import java.io.File

/** Isolated synthetic ledger; contribution is disabled and no platform/phone is operated. */
class CleanNavigationTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    private lateinit var vm:AppViewModel
    private val config=DriverConfig(efficiency=10.0,energyPrice=decimal("24"),maintenancePerKm=decimal("0.15"),
        dailyGoal=decimal("800"),greenKm=decimal("10"),greenHour=decimal("200"),yellowKm=decimal("8"),yellowHour=decimal("160"),
        planning=PlanningInputs(hours=decimal("6")),fareBases=Platform.entries.associateWith {FareBasis.DRIVER_PAYMENT},configured=true)
    @Before fun prepare() {
        val prefs=Preferences(ApplicationProvider.getApplicationContext())
        runBlocking {
            prefs.bindAccount("instrumentation-clean-ui",false)
            prefs.saveConfig(config)
            prefs.saveMarketConsent(ContributionConsent(false,"mx-tampico"))
            prefs.setDevelopmentAccess(true)
        }
        compose.runOnIdle {vm=ViewModelProvider(compose.activity)[AppViewModel::class.java]}
        compose.waitUntil(5000){vm.config.value.configured&&vm.ledger.value.owner==accountOwner("instrumentation-clean-ui")}
        runBlocking {
            vm.repository.clear()
            val now=System.currentTimeMillis()
            repeat(3){index->
                val at=now-index*86_400_000L-30*60_000
                val offer=Offer(platform=Platform.UBER,country=Country.MX,fare=decimal("180"),pickupKm=1.0,tripKm=9.0,pickupMinutes=3.0,tripMinutes=22.0,timestamp=at)
                vm.repository.trip(Trip(evaluation=Profitability.evaluate(offer,config),status=TripStatus.COMPLETED,finalIncome=decimal("180"),startedAt=at,finishedAt=at+25*60_000))
            }
        }
    }
    @After fun cleanup()=runBlocking {
        vm.stopRadar()
        val prefs=Preferences(ApplicationProvider.getApplicationContext())
        prefs.bindAccount("instrumentation-clean-ui",false)
        prefs.setDevelopmentAccess(false)
    }
    private fun shot(name:String){compose.waitForIdle();val context=ApplicationProvider.getApplicationContext<android.content.Context>();UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).takeScreenshot(File(context.getExternalFilesDir(null),"clean-$name.png"))}

    @Test fun finishedCardTripShowsTheOriginalOfferedAmountAndNoPendingIncome() {
        runBlocking {
            Preferences(ApplicationProvider.getApplicationContext()).confirmAccountCountry(Country.MX)
            val now = System.currentTimeMillis()
            val offer = Offer(platform = Platform.DIDI, country = Country.MX, fare = decimal("84.00"),
                pickupKm = 1.0, tripKm = 9.0, pickupMinutes = 2.0, tripMinutes = 18.0, timestamp = now - 30_000)
            val pending = Trip(evaluation = Profitability.evaluate(offer, config), automaticTracking = AutomaticTripTracking(now - 10_000))
            val nearDestination = DidiTripLifecycle.advance(pending, DidiTripScreen(DidiTripStage.CARD_FINISH), now - 2_000)
            vm.repository.trip(DidiTripLifecycle.advance(nearDestination, DidiTripScreen(DidiTripStage.RATING), now))
        }
        compose.waitUntil(5_000) { vm.ledger.value.trips.any { it.automaticTracking != null && it.incomeConfirmed } }
        compose.onNodeWithTag("nav_history").performClick()
        compose.onNodeWithText("Importes parciales:", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Completado · MXN 84.00").performScrollTo().assertIsDisplayed()
        shot("card-offered-amount")
        compose.onAllNodesWithText("Editar / confirmar").onFirst().performScrollTo().performClick()
        compose.onNodeWithText("Importe ofrecido: MXN 84.00").assertIsDisplayed()
        compose.onNodeWithText("Ingreso final recibido (sin comisión)").assertDoesNotExist()
    }

    @Test fun fourDestinationsSheetsAndReferenceApplicationKeepExistingCallbacks() {
        compose.onAllNodes(isSelectable()).assertCountEquals(4)
        shot("radar")
        compose.onNodeWithTag("nav_history").performClick()
        compose.onNodeWithTag("finance_chart").performScrollTo().assertIsDisplayed()
        shot("finances")
        compose.onNodeWithTag("nav_market").performClick()
        compose.onNodeWithText("Usar estos valores en mi Semáforo").performScrollTo().assertIsNotEnabled()
        shot("market")
        val now=System.currentTimeMillis()
        compose.runOnIdle {
            vm.marketResults.value=mapOf(
                MarketMetric.OFFER_PER_KM to AnalyticsResult(AnalyticsFilter(Country.MX,Platform.UBER,MarketMetric.OFFER_PER_KM,now-86_400_000,now,"mx-tampico",ServiceType.RIDE,FareBasis.DRIVER_PAYMENT),Availability.AVAILABLE,MarketSource.LOCAL,100,10,meanOfRatios=decimal("12")),
                MarketMetric.OFFER_PER_HOUR to AnalyticsResult(AnalyticsFilter(Country.MX,Platform.UBER,MarketMetric.OFFER_PER_HOUR,now-86_400_000,now,"mx-tampico",ServiceType.RIDE,FareBasis.DRIVER_PAYMENT),Availability.AVAILABLE,MarketSource.LOCAL,100,10,meanOfRatios=decimal("220"))
            )
        }
        compose.onNodeWithText("Usar estos valores en mi Semáforo").performScrollTo().performClick()
        compose.onNodeWithText("¿Aplicar referencias?").assertIsDisplayed()
        assertEquals(config.greenKm,runBlocking {vm.prefs.config.first().greenKm})
        compose.onNodeWithText("Aplicar").performClick()
        compose.waitUntil(5000){runBlocking {vm.prefs.config.first().greenKm==decimal("12")}}
        assertEquals(config.yellowKm,runBlocking {vm.prefs.config.first().yellowKm})
        compose.onNodeWithTag("nav_settings").performClick()
        shot("rules")
        compose.onNodeWithTag("nav_premium").performClick()
        compose.onNodeWithTag("dev_premium").performScrollTo().assertExists()
        shot("premium")
    }

    @Test fun expenseSheetPersistsThroughTheOriginalRepositoryCallback() {
        compose.onNodeWithText("+ Registrar gasto").performScrollTo().performClick()
        compose.onNodeWithText("Importe").performTextReplacement("45.50")
        UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).pressBack()
        compose.onNodeWithText("Guardar").performScrollTo().performClick()
        compose.waitUntil(5000){vm.ledger.value.expenses.any {it.amount==decimal("45.50")}}
        assertEquals(1,vm.ledger.value.expenses.count {it.amount==decimal("45.50")})
    }
}
