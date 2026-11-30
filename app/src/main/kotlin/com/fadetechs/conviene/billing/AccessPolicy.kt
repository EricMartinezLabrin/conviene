package com.fadetechs.conviene.billing

import com.fadetechs.conviene.core.Entitlement

internal const val DEVELOPMENT_ACCESS_MS = 86_400_000L

/** Debug grants have their own storage key and can never replace a verified Play purchase. */
internal fun effectiveEntitlement(verified: Entitlement, developmentUntil: Long?, now: Long, debugBuild: Boolean): Entitlement {
    if (debugBuild && developmentUntil != null && now >= developmentUntil - DEVELOPMENT_ACCESS_MS && now < developmentUntil) {
        return Entitlement(true, developmentUntil, developmentUntil - DEVELOPMENT_ACCESS_MS, "DEVELOPMENT")
    }
    return verified
}
