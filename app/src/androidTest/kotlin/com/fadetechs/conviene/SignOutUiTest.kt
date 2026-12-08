package com.fadetechs.conviene

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import com.fadetechs.conviene.core.Country
import com.fadetechs.conviene.ui.AppViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class SignOutUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun signOutIsVisibleInRulesCancellationKeepsAccountAndConfirmationStopsRadar() {
        require(android.os.Build.FINGERPRINT.contains("generic") || android.os.Build.MODEL.contains("sdk")) { "Use an isolated emulator" }
        val model = ViewModelProvider(compose.activity)[AppViewModel::class.java]
        val subject = "signout-ui-fixture"
        runBlocking {
            model.prefs.bindAccount(subject, false)
            model.prefs.confirmAccountCountry(Country.MX)
        }
        try {
            compose.waitUntil(10000) { model.accountSession.account.value == subject }
            compose.onNodeWithTag("nav_settings").performClick()
            compose.onNodeWithText("Mi cuenta").assertIsDisplayed()
            compose.onNodeWithTag("sign_out").assertIsDisplayed().performClick()
            compose.onNodeWithText("¿Cerrar sesión?").assertIsDisplayed()
            compose.onNodeWithText("Cancelar").performClick()
            compose.onNodeWithText("¿Cerrar sesión?").assertDoesNotExist()
            assertEquals(subject, model.accountSession.account.value)

            model.radar.active.value = true
            compose.onNodeWithTag("sign_out").performClick()
            compose.onAllNodesWithText("Cerrar sesión").onLast().performClick()
            compose.waitUntil(10000) { model.accountSession.account.value == null }
            assertFalse(model.radar.active.value)
        } finally {
            model.stopRadar()
            runBlocking { model.accountSession.signOut() }
        }
    }
}
