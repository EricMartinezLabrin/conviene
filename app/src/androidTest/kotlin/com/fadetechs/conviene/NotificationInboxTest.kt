package com.fadetechs.conviene

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.fadetechs.conviene.core.*
import com.fadetechs.conviene.data.*
import com.fadetechs.conviene.ui.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.launch
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.util.UUID

/** Synthetic local messages only. Run on an explicitly selected test emulator. */
class NotificationInboxTest {
    @get:Rule val compose=createComposeRule()
    private val prefs=Preferences(ApplicationProvider.getApplicationContext())
    private val subject="inbox-test-${UUID.randomUUID()}"
    private val owner=accountOwner(subject)
    private val message=InboxMessage(UUID.randomUUID().toString(),"Aviso de prueba","Tu cuenta tiene novedades.",1)

    @Before fun prepare()=runBlocking {
        require(android.os.Build.FINGERPRINT.contains("generic") || android.os.Build.MODEL.contains("sdk")) {"Use an isolated emulator"}
        prefs.bindAccount(subject,false)
    }

    @Test fun bellOpensInboxAndReadStateSurvivesNewPreferencesInstance() {
        runBlocking {assertTrue(prefs.receiveMessage(owner,message))}
        compose.setContent {
            val inbox by prefs.inbox.collectAsState(initial=AccountInbox())
            var open by remember {mutableStateOf(false)}
            val scope=rememberCoroutineScope()
            ConvieneTheme {
                Column {
                    ConvieneTopBar(DriverConfig(),"Ciudad",Entitlement(),{},{},inbox.messages.count {!it.read},{open=true})
                    if(open) NotificationInbox(inbox.messages,{open=false}) {id -> scope.launch {prefs.readMessage(inbox.owner,id)}}
                }
            }
        }
        compose.waitUntil(5_000) {compose.onAllNodesWithContentDescription("Notificaciones, 1 sin leer").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithContentDescription("Notificaciones, 1 sin leer").assertExists()
        compose.onNodeWithTag("notification_bell").performClick()
        compose.onNodeWithText(message.body).assertIsDisplayed()
        compose.onNodeWithText("Marcar como leída").performClick()
        compose.waitUntil(5_000) {compose.onAllNodesWithText("Leída").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("Leída").assertIsDisplayed()
        compose.onNodeWithContentDescription("Volver").performClick()
        compose.onNodeWithTag("notification_inbox").assertDoesNotExist()
        compose.onNodeWithContentDescription("Notificaciones").assertExists()
        runBlocking {
            val restored=Preferences(ApplicationProvider.getApplicationContext()).inbox.first()
            assertTrue(restored.messages.single().read)
            assertFalse(prefs.receiveMessage(owner,message))
            assertTrue(prefs.inbox.first().messages.single().read)
        }
    }

    @Test fun accountSwitchHidesHistoryAndRejectsDelayedWrites()=runBlocking {
        prefs.receiveMessage(owner,message)
        prefs.bindAccount("other-$subject",false)
        assertTrue(prefs.inbox.first().messages.isEmpty())
        assertFalse(prefs.receiveMessage(owner,message.copy(id=UUID.randomUUID().toString())))
        assertTrue(runCatching {prefs.readMessage(owner,message.id)}.isFailure)
        prefs.bindAccount(subject,false)
        assertEquals(listOf(message),prefs.inbox.first().messages)
    }

    @Test fun emptyInboxExplainsWhereMessagesWillAppear() {
        compose.setContent {ConvieneTheme {NotificationInbox(emptyList(),{},{})}}
        compose.onNodeWithText("Todavía no tienes notificaciones").assertIsDisplayed()
    }
}
