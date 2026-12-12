package com.fadetechs.conviene.server

import com.fadetechs.conviene.core.Country
import kotlinx.serialization.Serializable
import java.util.Locale
import java.util.UUID

@Serializable data class RegistrationInvitationInput(
    val id: String, val email: String, val name: String, val country: Country,
    val kind: String = "CUSTOMER", val phone: String = "", val parent: String = ""
) {
    internal fun normalized(): RegistrationInvitationInput {
        UUID.fromString(id)
        val result = copy(email = email.trim().lowercase(Locale.ROOT), name = name.trim(), phone = phone.trim())
        require(result.email.length <= 254 && result.email.matches(Regex("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")))
        require(result.name.isNotBlank() && result.name.length <= 120 && result.phone.length <= 40)
        require(kind in setOf("CUSTOMER", "LEADER", "SELLER"))
        return result
    }
}

@Serializable data class RegistrationInvitation(
    val id: String, val email: String, val name: String, val country: Country, val kind: String,
    val status: String, val createdAt: Long, val expiresAt: Long? = null, val canRetry: Boolean = false
)

internal const val INVITATION_METADATA_KEY = "conviene_invitation_id"
