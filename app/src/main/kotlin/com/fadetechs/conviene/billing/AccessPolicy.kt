package com.fadetechs.conviene.billing

import com.fadetechs.conviene.core.Entitlement

internal const val DEVELOPMENT_ACCESS_MS = 86_400_000L

internal enum class AnalysisAccess { ACTIVE, INACTIVE, UNAVAILABLE }

/** Only a successful account lookup can justify offering a purchase after a cache miss. */
internal suspend fun checkAnalysisAccess(
    read: suspend () -> Entitlement,
    refresh: suspend () -> Boolean,
    now: () -> Long = System::currentTimeMillis
): AnalysisAccess {
    if (read().permitsAnalysis(now())) return AnalysisAccess.ACTIVE
    val confirmed = refresh()
    return when {
        read().permitsAnalysis(now()) -> AnalysisAccess.ACTIVE
        confirmed -> AnalysisAccess.INACTIVE
        else -> AnalysisAccess.UNAVAILABLE
    }
}

/** Independent sources: a failed or inactive Play purchase never removes server-granted access. */
internal fun verifiedAccess(play: Entitlement, manual: Entitlement, now: Long, directDistribution: Boolean = false): Entitlement =
    // A manual APK may replace a Play installation: never reuse its cached purchase grant.
    if (directDistribution) manual
    else listOf(play, manual).filter { it.permitsAnalysis(now) }.maxByOrNull { it.expiresAt } ?: play

/** Debug grants have their own storage key and can never replace a verified Play purchase. */
internal fun effectiveEntitlement(verified: Entitlement, developmentUntil: Long?, now: Long, debugBuild: Boolean): Entitlement {
    if (debugBuild && developmentUntil != null && now >= developmentUntil - DEVELOPMENT_ACCESS_MS && now < developmentUntil) {
        return Entitlement(true, developmentUntil, developmentUntil - DEVELOPMENT_ACCESS_MS, "DEVELOPMENT")
    }
    return verified
}
