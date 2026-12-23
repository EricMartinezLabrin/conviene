package com.fadetechs.conviene.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.fadetechs.conviene.data.InboxMessage
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable internal fun NotificationInbox(messages: List<InboxMessage>, back: () -> Unit, read: (String) -> Unit) {
    LazyColumn(Modifier.fillMaxSize().testTag("notification_inbox"), contentPadding=PaddingValues(16.dp),
        verticalArrangement=Arrangement.spacedBy(16.dp)) {
        item {
            Row(verticalAlignment=Alignment.CenterVertically) {
                IconButton(back) {Icon(Icons.AutoMirrored.Filled.ArrowBack,"Volver")}
                Text("Notificaciones",style=MaterialTheme.typography.titleLarge)
            }
        }
        if(messages.isEmpty()) item {
            ContentCard {
                Text("Todavía no tienes notificaciones",style=MaterialTheme.typography.titleMedium)
                Text("Aquí aparecerán los mensajes de Conviene que recibas en este teléfono.",color=AppColors.muted)
            }
        }
        items(messages,key={it.id}) { message ->
            ContentCard(Modifier.testTag("message_${message.id}")) {
                Text(message.title,style=MaterialTheme.typography.titleMedium)
                Text(Instant.ofEpochMilli(message.receivedAt).atZone(ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")),style=MaterialTheme.typography.bodySmall,color=AppColors.muted)
                Text(message.body,style=MaterialTheme.typography.bodyMedium)
                if(message.read) StatePill("Leída",AppColors.muted)
                else {
                    StatePill("Sin leer",AppColors.green)
                    ActionButton({read(message.id)},Modifier.fillMaxWidth()) {Text("Marcar como leída")}
                }
            }
        }
    }
}
