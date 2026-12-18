package np.com.sudip.core.math

import kotlinx.serialization.Serializable

@Serializable
data class FinancialRatioSuite(
    val currentRatio: FixedDecimal,
    val quickRatio: FixedDecimal,
    val cashRatio: FixedDecimal,
    val debtToEquity: FixedDecimal,
    val interestCoverage: FixedDecimal,
    val grossProfitMarginPct: FixedDecimal,
    val operatingProfitMarginPct: FixedDecimal,
    val netProfitMarginPct: FixedDecimal,
    val roaPct: FixedDecimal,
    val roePct: FixedDecimal,
    val inventoryTurnover: FixedDecimal,
    val dsoDays: FixedDecimal,
    val dpoDays: FixedDecimal,
    val cashConversionCycleDays: FixedDecimal,
    val breakEvenRevenue: Money,
    val breakEvenUnits: FixedDecimal,
    val contributionMarginPct: FixedDecimal,
)

/**
 * Exact fixed-point Financial Ratio & Break-Even Engine.
 */
object FinancialRatioCalculator {

    private val HUNDRED = FixedDecimal.fromLong(100)
    private val DAYS_365 = FixedDecimal.fromLong(365)

    private fun safeRatio(numerator: Money, denominator: Money, scale: Int = 4): FixedDecimal {
        if (denominator.isZero()) return FixedDecimal.ZERO
        return FixedDecimal.fromMoney(numerator)
            .divide(FixedDecimal.fromMoney(denominator), scale, RoundingMode.HALF_UP)
    }

    private fun safePercent(numerator: Money, denominator: Money, scale: Int = 2): FixedDecimal {
        if (denominator.isZero()) return FixedDecimal.ZERO
        return FixedDecimal.fromMoney(numerator)
            .times(HUNDRED)
            .divide(FixedDecimal.fromMoney(denominator), scale, RoundingMode.HALF_UP)
    }

    fun compute(
        currentAssets: Money,
        inventory: Money,
        cashAndEquivalents: Money,
        currentLiabilities: Money,
        totalDebt: Money,
        totalEquity: Money,
        totalAssets: Money,
        revenue: Money,
        cogs: Money,
        operatingProfitEbit: Money,
        interestExpense: Money,
        netProfit: Money,
        accountsReceivable: Money,
        accountsPayable: Money,
        fixedCosts: Money,
        variableCosts: Money,
        sellingPricePerUnit: Money,
        variableCostPerUnit: Money,
    ): FinancialRatioSuite {
        val currentRatio = safeRatio(currentAssets, currentLiabilities)
        val quickRatio = safeRatio(currentAssets - inventory, currentLiabilities)
        val cashRatio = safeRatio(cashAndEquivalents, currentLiabilities)
        val debtToEquity = safeRatio(totalDebt, totalEquity)
        val interestCoverage = safeRatio(operatingProfitEbit, interestExpense)

        val grossProfit = revenue - cogs
        val grossMargin = safePercent(grossProfit, revenue)
        val operatingMargin = safePercent(operatingProfitEbit, revenue)
        val netMargin = safePercent(netProfit, revenue)

        val roa = safePercent(netProfit, totalAssets)
        val roe = safePercent(netProfit, totalEquity)

        val inventoryTurnover = safeRatio(cogs, inventory)
        val dio = if (inventoryTurnover.isZero()) FixedDecimal.ZERO else DAYS_365.divide(inventoryTurnover, 2, RoundingMode.HALF_UP)
        val dso = if (revenue.isZero()) FixedDecimal.ZERO else FixedDecimal.fromMoney(accountsReceivable).times(DAYS_365).divide(FixedDecimal.fromMoney(revenue), 2, RoundingMode.HALF_UP)
        val dpo = if (cogs.isZero()) FixedDecimal.ZERO else FixedDecimal.fromMoney(accountsPayable).times(DAYS_365).divide(FixedDecimal.fromMoney(cogs), 2, RoundingMode.HALF_UP)
        val ccc = dio + dso - dpo

        val contribution = revenue - variableCosts
        val contributionMarginRatio = if (revenue.isZero()) FixedDecimal.ZERO else FixedDecimal.fromMoney(contribution).divide(FixedDecimal.fromMoney(revenue), 6, RoundingMode.HALF_UP)
        val contributionMarginPct = (contributionMarginRatio * HUNDRED).rescale(2, RoundingMode.HALF_UP)

        val breakEvenRevenue = if (contributionMarginRatio.isZero()) {
            Money(0L, revenue.currency)
        } else {
            val revPaisa = FixedDecimal.fromScaled(fixedCosts.paisa, 0)
                .divide(contributionMarginRatio, 0, RoundingMode.HALF_UP)
                .roundToLong(0, RoundingMode.HALF_UP)
            Money(revPaisa, revenue.currency)
        }

        val unitContribution = sellingPricePerUnit - variableCostPerUnit
        val breakEvenUnits = if (unitContribution.paisa <= 0L) {
            FixedDecimal.ZERO
        } else {
            FixedDecimal.fromMoney(fixedCosts)
                .divide(FixedDecimal.fromMoney(unitContribution), 2, RoundingMode.HALF_UP)
        }

        return FinancialRatioSuite(
            currentRatio = currentRatio,
            quickRatio = quickRatio,
            cashRatio = cashRatio,
            debtToEquity = debtToEquity,
            interestCoverage = interestCoverage,
            grossProfitMarginPct = grossMargin,
            operatingProfitMarginPct = operatingMargin,
            netProfitMarginPct = netMargin,
            roaPct = roa,
            roePct = roe,
            inventoryTurnover = inventoryTurnover,
            dsoDays = dso,
            dpoDays = dpo,
            cashConversionCycleDays = ccc,
            breakEvenRevenue = breakEvenRevenue,
            breakEvenUnits = breakEvenUnits,
            contributionMarginPct = contributionMarginPct,
        )
    }
}
