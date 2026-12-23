package com.fadetechs.conviene.data

import kotlinx.serialization.Serializable

@Serializable
data class InboxMessage(
    val id: String,
    val title: String,
    val body: String,
    val receivedAt: Long,
    val read: Boolean = false
)

data class AccountInbox(val owner: String = "legacy", val messages: List<InboxMessage> = emptyList())

/** Keep receipt order and read state when the transport redelivers a message. */
internal fun List<InboxMessage>.receive(message: InboxMessage): List<InboxMessage> =
    if (any { it.id == message.id }) this else (listOf(message) + this).take(100)
