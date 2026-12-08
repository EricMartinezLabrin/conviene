package com.fadetechs.conviene.billing

import kotlin.test.*

class PricingTextTest {
    @Test fun annualSavingsCompareRenewalPricesInTheSameCurrencyAndRoundDown() {
        fun recurring(amount:Long,period:String,currency:String="MXN")=PricePhase("display",period,amount,0,Recurrence.INFINITE,currency)
        val monthly=listOf(recurring(100_000_000,"P1M"))
        assertEquals(16,annualSavingsPercent(monthly,listOf(recurring(1_000_000_000,"P1Y"))))
        assertNull(annualSavingsPercent(monthly,listOf(recurring(1_200_000_000,"P1Y"))))
        assertNull(annualSavingsPercent(monthly,listOf(recurring(1_300_000_000,"P1Y"))))
        assertNull(annualSavingsPercent(monthly,listOf(recurring(1_000_000_000,"P1Y","CLP"))))
        assertNull(annualSavingsPercent(monthly,listOf(recurring(1_000_000_000,"P3M"))))
        val trial=PricePhase("Gratis","P7D",0,1,Recurrence.FINITE,"MXN")
        assertEquals(16,annualSavingsPercent(listOf(trial)+monthly,listOf(trial,recurring(1_000_000_000,"P1Y"))))
        assertNull(annualSavingsPercent(listOf(trial),listOf(recurring(1_000_000_000,"P1Y"))))
        // BigDecimal avoids overflowing a Long when multiplying a large monthly amount by 12.
        assertEquals(91,annualSavingsPercent(listOf(recurring(Long.MAX_VALUE,"P1M")),listOf(recurring(Long.MAX_VALUE,"P1Y"))))
    }
    private fun phase(price: String, period: String, micros: Long, cycles: Int, recurrence: Recurrence) =
        PricePhase(price, period, micros, cycles, recurrence)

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
        val phases = listOf(phase("Gratis", "P7D", 0, 1, Recurrence.FINITE), phase("MXN 99.00", "P1M", 99_000_000, 0, Recurrence.INFINITE))
        assertEquals("Gratis durante 7 días, luego MXN 99.00 cada mes", describePricing(phases))
        assertTrue(renewalTerms(phases).startsWith("Se renueva automáticamente"))
    }

    @Test fun describesAnnualPlanWithoutTrial() {
        assertEquals("CLP 30.000 cada año", describePricing(listOf(phase("CLP 30.000", "P1Y", 30_000_000_000, 0, Recurrence.INFINITE))))
        assertEquals("Gratis durante 1 semana", describePricing(listOf(phase("Gratis", "P1W", 0, 1, Recurrence.FINITE))))
    }

    @Test fun discountForThreeCyclesSaysWhenThePriceChanges() {
        val phases = listOf(phase("MXN 49.00", "P1M", 49_000_000, 3, Recurrence.FINITE), phase("MXN 99.00", "P1M", 99_000_000, 0, Recurrence.INFINITE))
        assertEquals("MXN 49.00 cada mes durante 3 meses, luego MXN 99.00 cada mes", describePricing(phases))
        assertTrue(renewalTerms(phases).contains("último precio"))
    }

    @Test fun nonRecurringPhaseIsAOneTimeChargeWithoutRenewal() {
        val phases = listOf(phase("MXN 990.00", "P1Y", 990_000_000, 1, Recurrence.ONCE))
        assertEquals("Pago único de MXN 990.00 por 1 año", describePricing(phases))
        assertFalse(describePricing(phases).contains("cada"))
        assertTrue(renewalTerms(phases).startsWith("No se renueva automáticamente"))
    }

    @Test fun finiteSinglePaidCycleAndUnknownModeAreNotPresentedAsRecurring() {
        assertEquals("MXN 49.00 por 1 mes", describePricing(listOf(phase("MXN 49.00", "P1M", 49_000_000, 1, Recurrence.FINITE))))
        val unknown = listOf(phase("MXN 99.00", "P1M", 99_000_000, 0, Recurrence.UNKNOWN))
        assertFalse(describePricing(unknown).contains("cada"))
        assertTrue(renewalTerms(unknown).startsWith("Revisa en Google Play"))
    }
}
