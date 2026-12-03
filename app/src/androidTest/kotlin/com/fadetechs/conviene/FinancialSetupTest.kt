package com.fadetechs.conviene

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import com.fadetechs.conviene.core.*
import com.fadetechs.conviene.data.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.*
import androidx.core.view.WindowCompat

class FinancialSetupTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    private val original=DriverConfig(efficiency=10.0,energyPrice=decimal("24"),dailyGoal=decimal("800"),greenKm=decimal("10"),yellowKm=decimal("8"),greenHour=decimal("200"),yellowHour=decimal("160"),planning=PlanningInputs(hours=decimal("6")),configured=true)
    @Before fun bind()=runBlocking {val prefs=Preferences(ApplicationProvider.getApplicationContext());prefs.bindAccount("instrumentation-driver",false);prefs.saveConfig(original)}
    private fun text(value:String)=compose.onNodeWithText(value)
    private fun click(value:String){text(value).performScrollTo().performClick()}
    @Test fun themeUpdatesSystemBarContrast() {
        val prefs=Preferences(ApplicationProvider.getApplicationContext())
        fun isLight()=compose.runOnIdle {WindowCompat.getInsetsController(compose.activity.window,compose.activity.window.decorView).isAppearanceLightStatusBars}
        try {
            runBlocking {prefs.saveAppearance("LIGHT")}
            compose.waitUntil(5000){isLight()}
            runBlocking {prefs.saveAppearance("DARK")}
            compose.waitUntil(5000){!isLight()}
        }finally{runBlocking {prefs.saveAppearance("SYSTEM")}}
    }
    @Test fun wizardWithoutShiftDistanceKeepsManualThresholdsAndRequiresConfirmation() {
        compose.onNodeWithTag("nav_settings").performClick()
        compose.onNode(hasText("¿Cuánto cuesta un litro? (MXN)")).performScrollTo().performTextReplacement("25")
        click("Siguiente");click("Anterior")
        compose.onNode(hasText("¿Cuánto cuesta un litro? (MXN)")).assertTextContains("25")
        click("Siguiente");click("Siguiente")
        text("Kilómetros de toda tu jornada").assertDoesNotExist()
        text("Estimar mis kilómetros diarios").assertDoesNotExist()
        click("Siguiente")
        click("Consultar mis costos y referencias")
        text("Meta neta: 133.33 MXN/hora").performScrollTo().assertIsDisplayed()
        runBlocking {assertEquals(original,Preferences(ApplicationProvider.getApplicationContext()).config.first())}
        click("Revisar y guardar configuración")
        text("¿Aplicar estos valores?").assertIsDisplayed()
        runBlocking {assertEquals(original,Preferences(ApplicationProvider.getApplicationContext()).config.first())}
        text("Guardar cambios").performClick()
        compose.waitUntil(5000) {runBlocking {Preferences(ApplicationProvider.getApplicationContext()).config.first().energyPrice==decimal("25")}}
        runBlocking {
            val prefs=Preferences(ApplicationProvider.getApplicationContext());val saved=prefs.config.first()
            assertEquals(original.greenKm,saved.greenKm);assertEquals(original.yellowHour,saved.yellowHour)
            assertEquals(original,prefs.previousConfig.first())
        }
    }
}
