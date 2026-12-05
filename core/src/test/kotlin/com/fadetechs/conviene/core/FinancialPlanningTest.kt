package com.fadetechs.conviene.core

import kotlin.test.*
import java.math.BigDecimal
class FinancialPlanningTest {
    @Test fun costGuidanceWorksWithoutShiftDistanceAndIgnoresLegacyEstimates() {
        val config = DriverConfig(efficiency = 10.0, energyPrice = decimal("24"),
            maintenancePerKm = decimal("0.15"), dailyGoal = decimal("800"),
            planning = PlanningInputs(hours = decimal("6"), otherPerKm = decimal("0.10")))
        val result = FinancialPlanning.costGuidance(config)
        assertEquals(decimal("2.40"), result.energyPerKm.money(Country.MX))
        assertEquals(decimal("2.65"), result.operatingPerKm.money(Country.MX))
        assertEquals(decimal("133.33"), result.netGoalPerHour.money(Country.MX))
        assertEquals(result, FinancialPlanning.costGuidance(config.copy(planning = config.planning.copy(kilometres = decimal("500")))))
        assertFailsWith<IllegalArgumentException> { FinancialPlanning.costGuidance(config.copy(planning = config.planning.copy(hours = BigDecimal.ZERO))) }
        assertFailsWith<IllegalArgumentException> { FinancialPlanning.costGuidance(config.copy(efficiency = 0.0)) }
    }
    private val base = DriverConfig(efficiency = 10.0, energyPrice = decimal("24"), dailyGoal = decimal("800"), planning = PlanningInputs(decimal("6"), decimal("120")))
    @Test fun requiredExampleAppliesEightyPercentToNetGoal() {
        val result = FinancialPlanning.recommend(base, Platform.UBER)
        assertEquals(decimal("2.40"), result.energyPerKm.money(Country.MX))
        assertEquals(decimal("288.00"), result.dailyCosts.money(Country.MX))
        assertEquals(decimal("1088.00"), result.greenRevenue.money(Country.MX))
        assertEquals(decimal("928.00"), result.yellowRevenue.money(Country.MX))
        assertEquals(listOf("9.07", "181.33", "7.73", "154.67"), result.thresholds.run { listOf(greenKm, greenHour, yellowKm, yellowHour).map { it.money(Country.MX).toPlainString() } })
    }
    @Test fun additionalHoursIncludeAdditionalVariableCosts() {
        val result = FinancialPlanning.alternative(base, Platform.UBER, decimal("150"), decimal("20"))
        assertEquals(decimal("48.00"), result.operatingPerHour.money(Country.MX))
        assertEquals(decimal("102.00"), result.netPerHour.money(Country.MX))
        assertEquals(decimal("612.00"), result.netForShift.money(Country.MX))
        assertEquals(decimal("7.84"), result.requiredHours!!.money(Country.MX))
        assertNull(FinancialPlanning.alternative(base, Platform.UBER, decimal("40"), decimal("20")).requiredHours)
    }
    @Test fun costsAndCommissionAreNotDiscountedTwice() {
        val c = base.copy(maintenancePerKm = decimal("0.15"), commissions = mapOf(Platform.UBER to decimal("0.2")), planning = base.planning.copy(fixedDaily = decimal("40"), otherPerKm = decimal("0.1")))
        assertEquals(decimal("1447.50"), FinancialPlanning.recommend(c, Platform.UBER).greenRevenue.money(Country.MX))
        assertEquals(decimal("1158.00"), FinancialPlanning.recommend(c.copy(fareBases = mapOf(Platform.UBER to FareBasis.DRIVER_PAYMENT)), Platform.UBER).greenRevenue.money(Country.MX))
        assertEquals(decimal("0.15"), FinancialPlanning.maintenance(decimal("1500"), decimal("10000")).money(Country.MX))
        assertNotNull(FinancialPlanning.recommend(base.copy(maintenancePerKm=FinancialPlanning.maintenance(decimal("1000"),decimal("15000"))),Platform.UBER))
        assertEquals(decimal("120"), FinancialPlanning.dailyKilometres(decimal("200"), decimal("10"), decimal("6")))
    }
    @Test fun validationAndApplyingAreExplicit() {
        assertFailsWith<IllegalArgumentException>{FinancialPlanning.recommend(base.copy(dailyGoal=decimal("1E1000000")),Platform.UBER)}
        assertFailsWith<IllegalArgumentException>{FinancialPlanning.recommend(base.copy(commissions=mapOf(Platform.UBER to decimal("1E-1000000"))),Platform.UBER)}
        assertFailsWith<IllegalArgumentException> { FinancialPlanning.recommend(base.copy(planning = PlanningInputs()), Platform.UBER) }
        assertFailsWith<IllegalArgumentException> { FinancialPlanning.recommend(base.copy(commissions = mapOf(Platform.UBER to decimal("1"))), Platform.UBER) }
        assertEquals(decimal("0"), base.greenKm)
        assertNotEquals(base.greenKm, FinancialPlanning.recommend(base, Platform.UBER).thresholds.applyTo(base).greenKm)
        assertEquals(decimal("1088"), FinancialPlanning.recommend(base.copy(country = Country.CL), Platform.UBER).greenRevenue.money(Country.CL))
    }
}
