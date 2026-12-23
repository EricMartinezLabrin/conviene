package com.fadetechs.conviene.core

import kotlin.test.*

class MinimalSetupTest {
    private val config = DriverConfig(greenKm=decimal("10"), greenHour=decimal("240"),
        yellowKm=decimal("6"), yellowHour=decimal("120"))
    private fun offer(platform: Platform, fare: String) = Offer(platform=platform, country=Country.MX,
        fare=decimal(fare), pickupKm=1.0, tripKm=9.0,
        pickupMinutes=if(platform==Platform.INDRIVE) null else 5.0,
        tripMinutes=if(platform==Platform.INDRIVE) null else 15.0)

    @Test fun signalsAloneEvaluateEveryPlatformWithoutInventingCosts() {
        config.validate()
        for(platform in Platform.entries) {
            for((fare, level) in listOf("100" to Level.HIGH, "70" to Level.MEDIUM, "30" to Level.LOW)) {
                val result=Profitability.evaluate(offer(platform,fare),config)
                assertEquals(level,result.level)
                assertEquals(0,decimal(fare).divide(decimal("10")).compareTo(result.offeredPerKm))
                assertNull(result.energyCost)
                assertNull(result.net)
                assertNull(result.perKm)
                assertNull(result.perHour)
            }
        }
    }

    @Test fun partialOptionalCostsRemainUnknownUntilBothEnergyInputsExist() {
        val offer=offer(Platform.UBER,"100")
        for(partial in listOf(config.copy(efficiency=10.0),config.copy(energyPrice=decimal("20")))) {
            partial.validate()
            assertEquals(Level.HIGH,Profitability.evaluate(offer,partial).level)
            assertNull(Profitability.evaluate(offer,partial).net)
        }
        val complete=Profitability.evaluate(offer,config.copy(efficiency=10.0,energyPrice=decimal("20")))
        assertEquals(0,decimal("80").compareTo(complete.net))
    }

    @Test fun missingCostsDoNotBecomeZeroInFinancesAndCashStillWorks() {
        val trip=Trip(evaluation=Profitability.evaluate(offer(Platform.UBER,"100"),config),
            status=TripStatus.COMPLETED,finalIncome=decimal("100"))
        val expense=Expense(country=Country.MX,category=ExpenseCategory.FUEL,amount=decimal("20"))
        val report=Finance.summarize(listOf(trip),listOf(expense),emptyList())
        assertEquals(decimal("100"),report.income)
        assertEquals(decimal("80"),report.cashNet)
        assertNull(report.estimatedCosts)
        assertNull(report.estimatedNet)
        assertNull(report.perKm)
        assertNull(report.perHour)
    }

    @Test fun optionalDoesNotPermitInvalidValuesOrMissingSignals() {
        for(invalid in listOf(config.copy(efficiency=-1.0),config.copy(efficiency=Double.NaN),
            config.copy(energyPrice=decimal("-1")),config.copy(dailyGoal=decimal("-1")),
            config.copy(yellowKm=decimal("0")),config.copy(yellowHour=decimal("0")),
            config.copy(greenKm=decimal("5")))) {
            assertFailsWith<IllegalArgumentException> {invalid.validate()}
        }
    }
}
