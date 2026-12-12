package com.fadetechs.conviene.core

import kotlin.test.*

class OverlayPlacementTest {
    private val screen = ScreenBounds(0, 24, 400, 800)

    @Test fun protectsCloseAndRejectTouchTargetsRatherThanOnlyTheirText() {
        val touch = ScreenBounds(320, 100, 400, 180)
        val controls = rejectionControlBounds(listOf(
            ScreenText("×", 125, 350, right = 370, bottom = 145, interactionBounds = touch),
            ScreenText("", 700, 0, "app:id/btn_reject_offer", 400, 780),
            ScreenText("Pago $100; cerrar después", 100, 0, right = 400, bottom = 700)))
        assertEquals(listOf(touch, ScreenBounds(0, 700, 400, 780)), controls)
    }

    @Test fun movesAwayFromTopCloseAndBottomRejectIncludingMargin() {
        val controls = listOf(ScreenBounds(300, 40, 400, 120), ScreenBounds(0, 680, 400, 780))
        for (preferred in listOf(ScreenBounds(100, 40, 400, 220), ScreenBounds(0, 620, 300, 800))) {
            val placed = assertNotNull(safeOverlayBounds(screen, 300, 180, preferred, controls, 24))
            assertTrue(placed.top >= screen.top && placed.bottom <= screen.bottom)
            controls.forEach { assertFalse(placed.intersects(ScreenBounds(it.left - 24, it.top - 24, it.right + 24, it.bottom + 24))) }
        }
    }

    @Test fun fullOfferCanBeCoveredWhileRejectControlsStayClear() {
        val card = screen
        val reject = ScreenBounds(0, 680, 400, 780)
        val close = ScreenBounds(320, 24, 400, 96)
        val preferred = ScreenBounds(40, 200, 340, 440)
        val placed = assertNotNull(safeOverlayBounds(screen, 300, 240, preferred, listOf(close, reject), 24))
        assertTrue(placed.intersects(card))
        assertEquals(preferred, placed)
        assertFalse(placed.intersects(reject))
        assertFalse(placed.intersects(close))
    }

    @Test fun fullCardCanFailWhileMinimalVerdictFitsAndNeitherMayOverlapAnOffer() {
        val card = ScreenBounds(0, 180, 400, 800)
        val preferred = ScreenBounds(0, 200, 300, 440)
        assertNull(safeOverlayBounds(screen, 300, 240, preferred, listOf(card), 24))
        val minimal = assertNotNull(safeOverlayBounds(screen, 180, 60, preferred, listOf(card), 24))
        assertTrue(minimal.bottom <= 156)
        assertNull(safeOverlayBounds(screen, 180, 60, preferred, listOf(screen), 24))
    }

    @Test fun handlesRotationLargerTextAndMultipleCardsWithoutClipping() {
        val landscape = ScreenBounds(24, 0, 800, 400)
        val cards = listOf(ScreenBounds(350, 0, 570, 400), ScreenBounds(580, 0, 800, 400))
        val result = assertNotNull(safeOverlayBounds(landscape, 300, 350, cards[0], cards, 24))
        assertTrue(result.left >= 24 && result.right <= 326)
        assertNull(safeOverlayBounds(landscape, 300, 401, cards[0], cards, 24))
    }
}
