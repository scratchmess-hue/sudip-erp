package np.com.sudip.core.math

import kotlinx.serialization.Serializable

@Serializable
enum class NepalTaxDepreciationPool(
    val code: String,
    val ratePercent: Int,
    val isDecliningBalance: Boolean,
    val descriptionEn: String,
) {
    POOL_A("A", 5, true, "Buildings, structures & similar works (5%)"),
    POOL_B("B", 25, true, "Office equipment, furniture, computers (25%)"),
    POOL_C("C", 20, true, "Automobiles, buses, minibuses (20%)"),
    POOL_D("D", 15, true, "Construction, earth-moving, plant & machinery (15%)"),
    POOL_E("E", 0, false, "Intangible assets (Straight-line over useful life)"),
}

@Serializable
enum class NepalAdditionTranche(val numerator: Int, val denominator: Int, val label: String) {
    SHRAWAN_TO_POUSH(3, 3, "Shrawan-Poush (3/3 = 100%)"),
    MAGH_TO_CHAITRA(2, 3, "Magh-Chaitra (2/3)"),
    BAISAKH_TO_ASHADH(1, 3, "Baisakh-Ashadh (1/3)"),
}

@Serializable
data class NepalPoolAddition(
    val amount: Money,
    val tranche: NepalAdditionTranche,
)

@Serializable
data class NepalPoolDepreciationResult(
    val pool: NepalTaxDepreciationPool,
    val openingWdv: Money,
    val absorbedAdditions: Money,
    val unabsorbedAdditionsNextYear: Money,
    val disposalProceeds: Money,
    val depreciationBase: Money,
    val depreciationExpense: Money,
    val closingWdvBeforeUnabsorbed: Money,
    val closingWdvCarriedForward: Money,
)

@Serializable
data class EmiInstallment(
    val period: Int,
    val openingBalance: Money,
    val emiAmount: Money,
    val principalPaid: Money,
    val interestPaid: Money,
    val closingBalance: Money,
)

@Serializable
data class EmiScheduleResult(
    val principal: Money,
    val annualRatePercent: FixedDecimal,
    val tenureMonths: Int,
    val monthlyEmi: Money,
    val totalInterest: Money,
    val totalPayable: Money,
    val installments: List<EmiInstallment>,
)

/**
 * Depreciation & Time-Value-of-Money Engine (SLM, WDV, Nepal Income Tax Act Pool A-E,
 * Reducing-Balance & Flat EMI, EAR, NPV, IRR, CAGR, Daily-Product Savings Interest).
 */
object DepreciationAndFinancingEngine {

    private val HUNDRED = FixedDecimal.fromLong(100)
    private val TWELVE = FixedDecimal.fromLong(12)

    fun straightLineDepreciation(
        cost: Money,
        salvageValue: Money,
        usefulLifeYears: Int,
    ): Money {
        require(usefulLifeYears > 0) { "Useful life must be > 0" }
        require(cost >= salvageValue) { "Cost must be >= salvage value" }
        return (cost - salvageValue).divRound(usefulLifeYears.toLong(), RoundingMode.HALF_UP)
    }

    fun writtenDownValueDepreciation(
        openingWdv: Money,
        ratePercent: FixedDecimal,
    ): Pair<Money, Money> {
        val dep = openingWdv.percent(ratePercent, RoundingMode.HALF_UP)
        val closing = openingWdv - dep
        return dep to closing
    }

    /**
     * Nepal Income Tax Act 2058 (Section 19 & Schedule 2) Pool-Based Declining-Balance Depreciation:
     * Depreciation Basis = Opening WDV + Absorbed Additions - Disposal Proceeds
     * Absorbed Additions = sum(Addition * (3/3 for Shrawan-Poush, 2/3 for Magh-Chaitra, 1/3 for Baisakh-Ashadh))
     * Unabsorbed Additions = Total Additions - Absorbed Additions (carried into next year's Opening WDV)
     */
    fun nepalPoolDepreciation(
        pool: NepalTaxDepreciationPool,
        openingWdv: Money,
        additions: List<NepalPoolAddition>,
        disposalProceeds: Money = Money(0L, openingWdv.currency),
        poolEUsefulLifeYears: Int = 5,
    ): NepalPoolDepreciationResult {
        val currency = openingWdv.currency
        var totalAdditionsPaisa = 0L
        var absorbedPaisa = 0L

        for (add in additions) {
            require(add.amount.currency == currency) { "Currency mismatch" }
            totalAdditionsPaisa = Money.safeAdd(totalAdditionsPaisa, add.amount.paisa)
            val absorbed = FixedDecimal.fromScaled(add.amount.paisa, 0)
                .times(FixedDecimal.fromLong(add.tranche.numerator.toLong()))
                .divide(FixedDecimal.fromLong(add.tranche.denominator.toLong()), 0, RoundingMode.HALF_UP)
                .roundToLong(0, RoundingMode.HALF_UP)
            absorbedPaisa = Money.safeAdd(absorbedPaisa, absorbed)
        }

        val unabsorbedPaisa = Money.safeSubtract(totalAdditionsPaisa, absorbedPaisa)
        val rawBasis = Money.safeSubtract(
            Money.safeAdd(openingWdv.paisa, absorbedPaisa),
            disposalProceeds.paisa,
        )
        val basis = if (rawBasis > 0L) rawBasis else 0L

        val depPaisa = if (pool.isDecliningBalance) {
            Money(basis, currency).percent(FixedDecimal.fromLong(pool.ratePercent.toLong()), RoundingMode.HALF_UP).paisa
        } else {
            require(poolEUsefulLifeYears > 0) { "Pool E useful life must be > 0" }
            Money(basis, currency).divRound(poolEUsefulLifeYears.toLong(), RoundingMode.HALF_UP).paisa
        }

        val closingBeforeUnabsorbed = Money.safeSubtract(basis, depPaisa)
        val closingCarriedForward = Money.safeAdd(closingBeforeUnabsorbed, unabsorbedPaisa)

        return NepalPoolDepreciationResult(
            pool = pool,
            openingWdv = openingWdv,
            absorbedAdditions = Money(absorbedPaisa, currency),
            unabsorbedAdditionsNextYear = Money(unabsorbedPaisa, currency),
            disposalProceeds = disposalProceeds,
            depreciationBase = Money(basis, currency),
            depreciationExpense = Money(depPaisa, currency),
            closingWdvBeforeUnabsorbed = Money(closingBeforeUnabsorbed, currency),
            closingWdvCarriedForward = Money(closingCarriedForward, currency),
        )
    }

    /**
     * Reducing-Balance EMI: EMI = P * r * (1+r)^n / ((1+r)^n - 1)
     * Adjusts final installment principal so sum(principalPaid) == P to exact 0 paisa.
     */
    fun reducingBalanceEmiSchedule(
        principal: Money,
        annualRatePercent: FixedDecimal,
        tenureMonths: Int,
    ): EmiScheduleResult {
        require(principal.isPositive()) { "Principal must be positive" }
        require(tenureMonths > 0) { "Tenure must be > 0 months" }
        val currency = principal.currency

        val monthlyRate = annualRatePercent
            .divide(HUNDRED, 16, RoundingMode.HALF_UP)
            .divide(TWELVE, 16, RoundingMode.HALF_UP)

        val emiPaisa: Long = if (monthlyRate.isZero()) {
            principal.divRound(tenureMonths.toLong(), RoundingMode.HALF_UP).paisa
        } else {
            val onePlusR = FixedDecimal.ONE + monthlyRate
            val factor = onePlusR.pow(tenureMonths, scale = 16, rounding = RoundingMode.HALF_UP)
            val numerator = FixedDecimal.fromScaled(principal.paisa, 0) * monthlyRate * factor
            val denominator = factor - FixedDecimal.ONE
            numerator.divide(denominator, 0, RoundingMode.HALF_UP).roundToLong(0, RoundingMode.HALF_UP)
        }

        val installments = mutableListOf<EmiInstallment>()
        var balance = principal.paisa
        var totalInterest = 0L

        for (period in 1..tenureMonths) {
            val opening = balance
            val interest = if (monthlyRate.isZero()) {
                0L
            } else {
                (FixedDecimal.fromScaled(opening, 0) * monthlyRate)
                    .roundToLong(0, RoundingMode.HALF_UP)
            }
            val principalComponent: Long
            val actualEmi: Long
            if (period == tenureMonths) {
                principalComponent = opening
                actualEmi = Money.safeAdd(principalComponent, interest)
            } else {
                principalComponent = minOf(opening, Money.safeSubtract(emiPaisa, interest))
                actualEmi = Money.safeAdd(principalComponent, interest)
            }
            val closing = Money.safeSubtract(opening, principalComponent)
            totalInterest = Money.safeAdd(totalInterest, interest)
            installments += EmiInstallment(
                period = period,
                openingBalance = Money(opening, currency),
                emiAmount = Money(actualEmi, currency),
                principalPaid = Money(principalComponent, currency),
                interestPaid = Money(interest, currency),
                closingBalance = Money(closing, currency),
            )
            balance = closing
        }

        val totalPayable = Money.safeAdd(principal.paisa, totalInterest)
        return EmiScheduleResult(
            principal = principal,
            annualRatePercent = annualRatePercent,
            tenureMonths = tenureMonths,
            monthlyEmi = Money(emiPaisa, currency),
            totalInterest = Money(totalInterest, currency),
            totalPayable = Money(totalPayable, currency),
            installments = installments,
        )
    }

    fun flatRateEmi(
        principal: Money,
        annualRatePercent: FixedDecimal,
        tenureMonths: Int,
    ): Money {
        require(tenureMonths > 0) { "Tenure must be > 0" }
        val years = FixedDecimal.fromLong(tenureMonths.toLong()).divide(TWELVE, 12, RoundingMode.HALF_UP)
        val totalInterest = FixedDecimal.fromScaled(principal.paisa, 0)
            .times(annualRatePercent.divide(HUNDRED, 12, RoundingMode.HALF_UP))
            .times(years)
            .roundToLong(0, RoundingMode.HALF_UP)
        val totalPayable = Money(Money.safeAdd(principal.paisa, totalInterest), principal.currency)
        return totalPayable.divRound(tenureMonths.toLong(), RoundingMode.HALF_UP)
    }

    fun effectiveAnnualRatePercent(
        nominalAnnualRatePercent: FixedDecimal,
        compoundingPeriodsPerYear: Int,
    ): FixedDecimal {
        require(compoundingPeriodsPerYear > 0) { "Compounding periods must be > 0" }
        val rOverN = nominalAnnualRatePercent
            .divide(HUNDRED, 16, RoundingMode.HALF_UP)
            .divide(FixedDecimal.fromLong(compoundingPeriodsPerYear.toLong()), 16, RoundingMode.HALF_UP)
        val ear = (FixedDecimal.ONE + rOverN).pow(compoundingPeriodsPerYear, 16) - FixedDecimal.ONE
        return (ear * HUNDRED).rescale(4, RoundingMode.HALF_UP)
    }

    /**
     * Daily-product savings interest: sum(dailyBalance * days) * annualRate / (365 * 100)
     */
    fun dailyProductSavingsInterest(
        dailyBalancesWithDays: List<Pair<Money, Int>>,
        annualRatePercent: FixedDecimal,
        currency: String = "NPR",
    ): Money {
        var productPaisaDays = BigInt.ZERO
        for ((bal, days) in dailyBalancesWithDays) {
            require(days >= 0) { "Days must be >= 0" }
            productPaisaDays += BigInt.fromLong(bal.paisa) * BigInt.fromLong(days.toLong())
        }
        val num = FixedDecimal(productPaisaDays, 0) * annualRatePercent
        val den = FixedDecimal.fromLong(36500L)
        val interestPaisa = num.divide(den, 0, RoundingMode.HALF_UP).roundToLong(0, RoundingMode.HALF_UP)
        return Money(interestPaisa, currency)
    }

    /**
     * Net Present Value (NPV) for periodic cash flows starting at t=0.
     */
    fun npv(
        discountRatePercent: FixedDecimal,
        cashFlows: List<Money>,
    ): Money {
        require(cashFlows.isNotEmpty()) { "Cash flows must not be empty" }
        val currency = cashFlows.first().currency
        val rate = discountRatePercent.divide(HUNDRED, 16, RoundingMode.HALF_UP)
        val onePlusR = FixedDecimal.ONE + rate
        var acc = FixedDecimal.ZERO
        for (t in cashFlows.indices) {
            val cf = FixedDecimal.fromScaled(cashFlows[t].paisa, 0)
            val denom = if (t == 0) FixedDecimal.ONE else onePlusR.pow(t, 16)
            acc += cf.divide(denom, 8, RoundingMode.HALF_UP)
        }
        return Money(acc.roundToLong(0, RoundingMode.HALF_UP), currency)
    }

    /**
     * Internal Rate of Return (IRR) via bounded Newton-Raphson with epsilon guard.
     * Returns percentage (e.g., 14.52 for 14.52%).
     */
    @NonCurrencyMath
    fun irrPercent(
        cashFlows: List<Money>,
        initialGuess: FixedDecimal = FixedDecimal.parse("0.1"),
        maxIterations: Int = 200,
        epsilon: FixedDecimal = FixedDecimal.parse("0.000000001"),
    ): FixedDecimal {
        require(cashFlows.size >= 2) { "Need at least 2 cash flows for IRR" }
        val flows = DoubleArray(cashFlows.size) { i -> cashFlows[i].paisa.toDouble() / 100.0 }
        val scaledPct = MathTranscendentals.solveIrrNewtonRaphson(
            flows = flows,
            initialGuess = initialGuess.toPlainString().toDouble(),
            maxIterations = maxIterations,
            epsilon = epsilon.toPlainString().toDouble(),
        )
        return FixedDecimal.fromScaled(scaledPct, 4)
    }

    @NonCurrencyMath
    fun cagrPercent(
        beginningValue: Money,
        endingValue: Money,
        years: Int,
    ): FixedDecimal {
        require(beginningValue.isPositive() && endingValue.isPositive() && years > 0) {
            "Values and years must be positive for CAGR"
        }
        val ratio = endingValue.paisa.toDouble() / beginningValue.paisa.toDouble()
        val cagr = MathTranscendentals.pow(ratio, 1.0 / years.toDouble()) - 1.0
        val scaled = kotlin.math.round(cagr * 100.0 * 10000.0).toLong()
        return FixedDecimal.fromScaled(scaled, 4)
    }
}
