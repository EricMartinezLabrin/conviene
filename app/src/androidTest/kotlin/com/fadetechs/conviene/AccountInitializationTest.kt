package com.fadetechs.conviene

import androidx.activity.compose.setContent
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fadetechs.conviene.ui.AccountSignInGate
import com.fadetechs.conviene.ui.ConvieneTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Run only on an explicitly selected isolated emulator, never a driver's phone. */
@RunWith(AndroidJUnit4::class)
class AccountInitializationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun authContentIsNotComposedUntilSettingsFinishLoading() {
        val ready = mutableStateOf(false)
        var authCompositions = 0
        compose.runOnUiThread { compose.activity.setContent {
            ConvieneTheme("DARK") {
                AccountSignInGate(ready.value, false, {}) {
                    authCompositions++
                    Text("Formulario listo")
                }
            }
        } }
        compose.onNodeWithText("Preparando el inicio de sesión…").assertIsDisplayed()
        compose.onNodeWithText("Formulario listo").assertDoesNotExist()
        compose.runOnIdle { assertEquals(0, authCompositions); ready.value = true }
        compose.onNodeWithText("Formulario listo").assertIsDisplayed()
        compose.onNodeWithText("Preparando el inicio de sesión…").assertDoesNotExist()
    }

    @Test fun failedInitializationCanRetryWithoutShowingAnEmptyForm() {
        val ready = mutableStateOf(false)
        val failed = mutableStateOf(true)
        var retries = 0
        compose.runOnUiThread { compose.activity.setContent {
            ConvieneTheme("DARK") {
                AccountSignInGate(ready.value, failed.value, { retries++; failed.value = false }) { Text("Formulario listo") }
            }
        } }
        compose.onNodeWithText("Formulario listo").assertDoesNotExist()
        compose.onNodeWithText("Reintentar acceso").performClick()
        compose.runOnIdle { assertEquals(1, retries) }
        compose.onNodeWithText("Preparando el inicio de sesión…").assertIsDisplayed()
        compose.runOnIdle { ready.value = true }
        compose.onNodeWithText("Formulario listo").assertIsDisplayed()
    }
}
