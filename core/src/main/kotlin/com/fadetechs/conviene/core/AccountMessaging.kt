package com.fadetechs.conviene.core

import kotlinx.serialization.Serializable

@Serializable data class PremiumHistory(val everPremium: Boolean, val complete: Boolean)
@Serializable data class PushRegistration(val token: String)
@Serializable data class PushRegistered(val registered: Boolean = true)
