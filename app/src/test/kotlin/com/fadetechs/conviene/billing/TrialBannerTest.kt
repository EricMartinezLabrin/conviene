package com.fadetechs.conviene.billing

import com.fadetechs.conviene.core.PremiumHistory
import kotlin.test.*

class TrialBannerTest {
    private fun phase(period: String="P7D", price: Long=0, cycles: Int=1)=PricePhase("Gratis",period,price,cycles,Recurrence.FINITE)
    @Test fun onlySevenDayFreeOffersAdvertiseSevenDays() {
        assertTrue(offersSevenDayTrial(listOf(phase())))
        assertTrue(offersSevenDayTrial(listOf(phase("P1W"))))
        assertFalse(offersSevenDayTrial(listOf(phase("P3D"))))
        assertFalse(offersSevenDayTrial(listOf(phase("P1M"))))
        assertFalse(offersSevenDayTrial(listOf(phase(price=100))))
        assertFalse(offersSevenDayTrial(listOf(phase(cycles=2))))
        assertFalse(offersSevenDayTrial(emptyList()))
    }
    @Test fun formerPremiumAndUnknownHistoryNeverSeeNewCustomerTrialBanner() {
        assertTrue(showTrialBanner(PremiumHistory(false,true),false,true))
        assertFalse(showTrialBanner(PremiumHistory(true,true),false,true))
        assertFalse(showTrialBanner(PremiumHistory(false,false),false,true))
        assertFalse(showTrialBanner(null,false,true))
        assertFalse(showTrialBanner(PremiumHistory(false,true),true,true))
        assertFalse(showTrialBanner(PremiumHistory(false,true),false,false))
    }
}
