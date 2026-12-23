package com.fadetechs.conviene.service

import java.util.UUID

internal data class AccountNotification(val id: String, val title: String, val body: String)

internal fun accountNotification(data: Map<String,String>, owner: String): AccountNotification? {
    if(owner=="legacy" || data["account"]!=owner)return null
    val id=data["id"] ?: return null
    if(runCatching {UUID.fromString(id)}.isFailure)return null
    val title=data["title"] ?: return null
    val body=data["body"] ?: return null
    if(title.length !in 1..80 || body.length !in 1..500)return null
    return AccountNotification(id,title,body)
}
