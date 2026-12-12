package com.fadetechs.conviene.service

import org.junit.Test
import org.junit.Assert.*

class AccessibilityHealthTest {
    @Test fun disabledPermissionAlwaysRequiresActivationEvenWithOldConnectionEvidence() {
        assertEquals(AccessibilityHealth.DISABLED, accessibilityHealth(false, true, 20_000, 0))
    }
    @Test fun enabledButUnboundServiceHasConnectionGraceBeforeRequestingRestart() {
        assertEquals(AccessibilityHealth.CONNECTING, accessibilityHealth(true, false, 9_999, 0))
        assertEquals(AccessibilityHealth.RESTART_REQUIRED, accessibilityHealth(true, false, 10_000, 0))
        assertEquals(AccessibilityHealth.CONNECTING, accessibilityHealth(true, false, 20_000, 20_000))
    }
    @Test fun connectedServiceStaysHealthyRegardlessOfTimeWithoutOffers() {
        assertEquals(AccessibilityHealth.READY, accessibilityHealth(true, true, 86_400_000, 0))
    }
}
