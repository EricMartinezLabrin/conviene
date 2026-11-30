package com.fadetechs.conviene.billing

import kotlin.test.*

class PricingTextTest {
    @Test fun translatesPlayPeriodsInsteadOfShowingIsoCodes() {
        assertEquals("mes", billingPeriodLabel("P1M"))
        assertEquals("año", billingPeriodLabel("P1Y"))
        assertEquals("7 días", billingPeriodLabel("P7D"))
        assertEquals("3 meses", billingPeriodLabel("P3M"))
        assertEquals("semana", billingPeriodLabel("P1W"))
    }

    @Test fun unknownPeriodIsShownUnchangedRatherThanGuessed() {
        assertEquals("P1M2D", billingPeriodLabel("P1M2D"))
    }

    @Test fun describesTrialThenRecurringPrice() {
        val phases = listOf(PricePhase("Gratis", "P7D", 0), PricePhase("MXN 99.00", "P1M", 99_000_000))
        assertEquals("Gratis durante 7 días, luego MXN 99.00 cada mes", describePricing(phases))
    }

    @Test fun describesAnnualPlanWithoutTrial() {
        assertEquals("CLP 30.000 cada año", describePricing(listOf(PricePhase("CLP 30.000", "P1Y", 30_000_000_000))))
        assertEquals("Gratis durante 1 semana", describePricing(listOf(PricePhase("Gratis", "P1W", 0))))
    }
}
