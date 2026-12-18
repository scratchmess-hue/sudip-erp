package np.com.sudip.core.math

import kotlinx.serialization.Serializable

@Serializable
enum class VatRate(val percent: Int, val code: String) {
    STANDARD_13(13, "VAT13"),
    SPECIAL_5(5, "VAT5"),
    ZERO_RATED(0, "VAT0"),
    EXEMPT(0, "EXEMPT"),
}

@Serializable
data class VatCalculationResult(
    val taxableAmount: Money,
    val vatRate: VatRate,
    val grossVat: Money,
    val digitalPaymentDiscount: Money,
    val netVatPayable: Money,
    val totalInvoiceAmount: Money,
)

@Serializable
data class NepalPayrollInput(
    val monthlyBasicSalary: Money,
    val monthlyAllowances: Money,
    val monthsWorked: Int = 12,
    val isSsfEnrolled: Boolean = true,
    val isPensionOrSoleProprietor: Boolean = false,
    val isFemaleRemunerationCreditEligible: Boolean = false,
    val annualAdditionalRetirementContribution: Money = Money.ZERO_NPR,
    val annualLifeInsurancePremium: Money = Money.ZERO_NPR,
    val annualHealthInsurancePremium: Money = Money.ZERO_NPR,
    val annualChildrenTuitionFee: Money = Money.ZERO_NPR,
    val ssfBasicSalaryCeilingMonthly: Money? = null,
)

@Serializable
data class NepalPayrollTaxResult(
    val annualGrossIncome: Money,
    val annualBasicSalary: Money,
    val ssfEmployee11Pct: Money,
    val ssfEmployer20Pct: Money,
    val ssfTotal31Pct: Money,
    val retirementFundDeduction: Money,
    val childrenEducationDeduction: Money,
    val lifeInsuranceDeduction: Money,
    val healthInsuranceDeduction: Money,
    val taxableIncome: Money,
    val slab1Sst1Pct: Money,
    val slab2Tax10Pct: Money,
    val slab3Tax20Pct: Money,
    val slab4Tax27Pct: Money,
    val slab5Tax29Pct: Money,
    val grossTaxBeforeCredit: Money,
    val femaleTaxCredit10Pct: Money,
    val netAnnualTax: Money,
    val monthlyTds: Money,
    val monthlyNetTakeHome: Money,
)

@Serializable
data class CustomsLandedCostResult(
    val cifValue: Money,
    val customsDuty: Money,
    val exciseDuty: Money,
    val freightAndInsurance: Money,
    val totalLandedCostExclVat: Money,
    val vat13Pct: Money,
    val totalWithVat: Money,
    val perUnitLandedCostExclVat: Money,
)

@Serializable
data class EvmMetrics(
    val plannedValue: Money,
    val earnedValue: Money,
    val actualCost: Money,
    val budgetAtCompletion: Money,
    val costVariance: Money,
    val scheduleVariance: Money,
    val cpi: FixedDecimal,
    val spi: FixedDecimal,
    val eac: Money,
    val vac: Money,
)

@Serializable
data class HospitalityMetrics(
    val adr: Money,
    val occupancyPct: FixedDecimal,
    val revPar: Money,
    val foodCostPct: FixedDecimal,
)

@Serializable
data class PearlsRatios(
    val p1AllowanceForLoanLossToDelinquentGt12mPct: FixedDecimal,
    val p2NetAllowanceToDelinquent1To12mPct: FixedDecimal,
    val e1NetLoansToTotalAssetsPct: FixedDecimal,
    val e5SavingsDepositsToTotalAssetsPct: FixedDecimal,
    val e6ExternalCreditToTotalAssetsPct: FixedDecimal,
    val e9InstitutionalCapitalToTotalAssetsPct: FixedDecimal,
    val a1TotalLoanDelinquencyParPct: FixedDecimal,
    val a2NonEarningAssetsToTotalAssetsPct: FixedDecimal,
    val r1NetLoanIncomeRatePct: FixedDecimal,
    val r5FinancialCostOfDepositsPct: FixedDecimal,
    val r7OperatingExpensesToAvgAssetsPct: FixedDecimal,
    val r9NetIncomeToAvgAssetsRoaPct: FixedDecimal,
    val l1LiquidAssetsMinusStPayablesToDepositsPct: FixedDecimal,
    val l2LiquidityReservesToDepositsPct: FixedDecimal,
    val s1GrowthInTotalAssetsPct: FixedDecimal,
)

object TaxAndSectorMathEngine {

    private val HUNDRED = FixedDecimal.fromLong(100)
    private val TEN = FixedDecimal.fromLong(10)

    /**
     * Nepal VAT (13%, 5%, 0%, Exempt) + 10% Digital Payment VAT Discount.
     */
    fun calculateVat(
        taxableAmount: Money,
        rate: VatRate,
        isDigitalPayment: Boolean,
    ): VatCalculationResult {
        val grossVat = if (rate.percent == 0) {
            Money(0L, taxableAmount.currency)
        } else {
            taxableAmount.percent(FixedDecimal.fromLong(rate.percent.toLong()), RoundingMode.HALF_UP)
        }
        val discount = if (isDigitalPayment && grossVat.isPositive()) {
            grossVat.percent(TEN, RoundingMode.HALF_UP)
        } else {
            Money(0L, taxableAmount.currency)
        }
        val netVat = grossVat - discount
        return VatCalculationResult(
            taxableAmount = taxableAmount,
            vatRate = rate,
            grossVat = grossVat,
            digitalPaymentDiscount = discount,
            netVatPayable = netVat,
            totalInvoiceAmount = taxableAmount + netVat,
        )
    }

    /**
     * Nepal Finance Act 2083 (FY 2083/84) Unified Salary Tax + SSF 31% + Statutory Deductions & Credits.
     * Slabs:
     * - 0 - 10,00,000: 1% SST (waived if SSF enrolled, pensioner, or sole proprietor)
     * - 10,00,000 - 15,00,000: 10%
     * - 15,00,000 - 25,00,000: 20%
     * - 25,00,000 - 40,00,000: 27%
     * - > 40,00,000: 29%
     */
    fun calculateNepalPayrollTax(input: NepalPayrollInput): NepalPayrollTaxResult {
        val c = input.monthlyBasicSalary.currency
        val m = input.monthsWorked.toLong()
        val annualBasic = input.monthlyBasicSalary * m
        val annualAllowance = input.monthlyAllowances * m
        val annualGross = annualBasic + annualAllowance

        val monthlySsfBase = input.ssfBasicSalaryCeilingMonthly?.let { minOf(input.monthlyBasicSalary, it) }
            ?: input.monthlyBasicSalary
        val annualSsfBase = monthlySsfBase * m

        val ssfEmp = if (input.isSsfEnrolled) annualSsfBase.percent(FixedDecimal.fromLong(11), RoundingMode.HALF_UP) else Money(0L, c)
        val ssfEr = if (input.isSsfEnrolled) annualSsfBase.percent(FixedDecimal.fromLong(20), RoundingMode.HALF_UP) else Money(0L, c)
        val ssfTotal = ssfEmp + ssfEr

        val actualRetirement = ssfEmp + input.annualAdditionalRetirementContribution
        val oneThirdGross = annualGross.divRound(3L, RoundingMode.DOWN)
        val cap5L = Money.of(500_000L, 0, c)
        val retirementDeduction = minOf(oneThirdGross, minOf(cap5L, actualRetirement))

        val edu25Pct = input.annualChildrenTuitionFee.percent(FixedDecimal.fromLong(25), RoundingMode.DOWN)
        val eduCap = Money.of(25_000L, 0, c)
        val eduDeduction = minOf(edu25Pct, eduCap)

        val lifeCap = Money.of(40_000L, 0, c)
        val lifeDeduction = minOf(input.annualLifeInsurancePremium, lifeCap)

        val healthCap = Money.of(20_000L, 0, c)
        val healthDeduction = minOf(input.annualHealthInsurancePremium, healthCap)

        val totalDeductions = retirementDeduction + eduDeduction + lifeDeduction + healthDeduction
        val taxable = (annualGross - totalDeductions).let { if (it.isNegative()) Money(0L, c) else it }

        val s1Cap = Money.of(1_000_000L, 0, c)
        val s2Cap = Money.of(1_500_000L, 0, c)
        val s3Cap = Money.of(2_500_000L, 0, c)
        val s4Cap = Money.of(4_000_000L, 0, c)

        val amt1 = minOf(taxable, s1Cap)
        val amt2 = if (taxable > s1Cap) minOf(taxable, s2Cap) - s1Cap else Money(0L, c)
        val amt3 = if (taxable > s2Cap) minOf(taxable, s3Cap) - s2Cap else Money(0L, c)
        val amt4 = if (taxable > s3Cap) minOf(taxable, s4Cap) - s3Cap else Money(0L, c)
        val amt5 = if (taxable > s4Cap) taxable - s4Cap else Money(0L, c)

        val waiveSst = input.isSsfEnrolled || input.isPensionOrSoleProprietor
        val tax1 = if (waiveSst) Money(0L, c) else amt1.percent(FixedDecimal.fromLong(1), RoundingMode.HALF_UP)
        val tax2 = amt2.percent(FixedDecimal.fromLong(10), RoundingMode.HALF_UP)
        val tax3 = amt3.percent(FixedDecimal.fromLong(20), RoundingMode.HALF_UP)
        val tax4 = amt4.percent(FixedDecimal.fromLong(27), RoundingMode.HALF_UP)
        val tax5 = amt5.percent(FixedDecimal.fromLong(29), RoundingMode.HALF_UP)

        val grossTax = tax1 + tax2 + tax3 + tax4 + tax5
        val credit = if (input.isFemaleRemunerationCreditEligible) {
            grossTax.percent(TEN, RoundingMode.HALF_UP)
        } else {
            Money(0L, c)
        }
        val netAnnualTax = grossTax - credit
        val monthlyTds = netAnnualTax.divRound(m, RoundingMode.HALF_UP)
        val monthlyGross = annualGross.divRound(m, RoundingMode.HALF_UP)
        val monthlySsfEmp = ssfEmp.divRound(m, RoundingMode.HALF_UP)
        val monthlyTakeHome = monthlyGross - monthlySsfEmp - monthlyTds

        return NepalPayrollTaxResult(
            annualGrossIncome = annualGross,
            annualBasicSalary = annualBasic,
            ssfEmployee11Pct = ssfEmp,
            ssfEmployer20Pct = ssfEr,
            ssfTotal31Pct = ssfTotal,
            retirementFundDeduction = retirementDeduction,
            childrenEducationDeduction = eduDeduction,
            lifeInsuranceDeduction = lifeDeduction,
            healthInsuranceDeduction = healthDeduction,
            taxableIncome = taxable,
            slab1Sst1Pct = tax1,
            slab2Tax10Pct = tax2,
            slab3Tax20Pct = tax3,
            slab4Tax27Pct = tax4,
            slab5Tax29Pct = tax5,
            grossTaxBeforeCredit = grossTax,
            femaleTaxCredit10Pct = credit,
            netAnnualTax = netAnnualTax,
            monthlyTds = monthlyTds,
            monthlyNetTakeHome = monthlyTakeHome,
        )
    }

    /**
     * Border Customs Landed Cost Calculator.
     */
    fun calculateCustomsLandedCost(
        cifValue: Money,
        customsRatePercent: FixedDecimal,
        exciseRatePercent: FixedDecimal,
        freightAndInsurance: Money,
        quantityUnits: Long,
        vatRate: VatRate = VatRate.STANDARD_13,
    ): CustomsLandedCostResult {
        require(quantityUnits > 0L) { "Quantity must be > 0" }
        val customsDuty = cifValue.percent(customsRatePercent, RoundingMode.HALF_UP)
        val exciseBase = cifValue + customsDuty
        val exciseDuty = exciseBase.percent(exciseRatePercent, RoundingMode.HALF_UP)
        val totalExclVat = cifValue + customsDuty + exciseDuty + freightAndInsurance
        val vat = calculateVat(totalExclVat, vatRate, isDigitalPayment = false).netVatPayable
        val perUnit = totalExclVat.divRound(quantityUnits, RoundingMode.HALF_UP)
        return CustomsLandedCostResult(
            cifValue = cifValue,
            customsDuty = customsDuty,
            exciseDuty = exciseDuty,
            freightAndInsurance = freightAndInsurance,
            totalLandedCostExclVat = totalExclVat,
            vat13Pct = vat,
            totalWithVat = totalExclVat + vat,
            perUnitLandedCostExclVat = perUnit,
        )
    }

    /**
     * Construction Earned Value Management (EVM).
     */
    fun calculateEvm(
        pv: Money,
        ev: Money,
        ac: Money,
        bac: Money,
    ): EvmMetrics {
        val cv = ev - ac
        val sv = ev - pv
        val cpi = if (ac.isZero()) FixedDecimal.ZERO else FixedDecimal.fromMoney(ev).divide(FixedDecimal.fromMoney(ac), 4, RoundingMode.HALF_UP)
        val spi = if (pv.isZero()) FixedDecimal.ZERO else FixedDecimal.fromMoney(ev).divide(FixedDecimal.fromMoney(pv), 4, RoundingMode.HALF_UP)
        val eac = if (cpi.isZero()) bac else Money(
            FixedDecimal.fromScaled(bac.paisa, 0).divide(cpi, 0, RoundingMode.HALF_UP).roundToLong(0, RoundingMode.HALF_UP),
            bac.currency,
        )
        val vac = bac - eac
        return EvmMetrics(pv, ev, ac, bac, cv, sv, cpi, spi, eac, vac)
    }

    /**
     * Hospitality ADR, Occupancy %, RevPAR, Food Cost %.
     */
    fun calculateHospitalityMetrics(
        roomRevenue: Money,
        roomsSold: Long,
        totalAvailableRooms: Long,
        foodCost: Money,
        foodRevenue: Money,
    ): HospitalityMetrics {
        val c = roomRevenue.currency
        val adr = if (roomsSold <= 0L) Money(0L, c) else roomRevenue.divRound(roomsSold, RoundingMode.HALF_UP)
        val occPct = if (totalAvailableRooms <= 0L) FixedDecimal.ZERO else {
            FixedDecimal.fromLong(roomsSold).times(HUNDRED)
                .divide(FixedDecimal.fromLong(totalAvailableRooms), 2, RoundingMode.HALF_UP)
        }
        val revPar = if (totalAvailableRooms <= 0L) Money(0L, c) else roomRevenue.divRound(totalAvailableRooms, RoundingMode.HALF_UP)
        val foodCostPct = if (foodRevenue.isZero()) FixedDecimal.ZERO else {
            FixedDecimal.fromMoney(foodCost).times(HUNDRED)
                .divide(FixedDecimal.fromMoney(foodRevenue), 2, RoundingMode.HALF_UP)
        }
        return HospitalityMetrics(adr, occPct, revPar, foodCostPct)
    }

    /**
     * Hydropower / Microgrid Technical & Commercial Loss %.
     */
    fun calculateUtilityLossPercent(
        generatedKwh: FixedDecimal,
        billedKwh: FixedDecimal,
    ): FixedDecimal {
        if (generatedKwh.isZero()) return FixedDecimal.ZERO
        return (generatedKwh - billedKwh).times(HUNDRED).divide(generatedKwh, 2, RoundingMode.HALF_UP)
    }

    /**
     * Cooperative NPA Provisioning (35% for 1-12m delinquent, 100% for >12m delinquent).
     */
    fun calculateCooperativeNpaProvision(
        delinquent1To12Months: Money,
        delinquentOver12Months: Money,
    ): Money {
        val p1 = delinquent1To12Months.percent(FixedDecimal.fromLong(35), RoundingMode.HALF_UP)
        val p2 = delinquentOver12Months
        return p1 + p2
    }

    /**
     * All 15 NEFSCUN PEARLS Financial Ratios.
     */
    fun calculatePearlsRatios(
        allowanceForLoanLoss: Money,
        delinquentGt12m: Money,
        delinquent1To12m: Money,
        netLoans: Money,
        totalAssets: Money,
        prevTotalAssets: Money,
        savingsDeposits: Money,
        externalCredit: Money,
        institutionalCapital: Money,
        nonEarningAssets: Money,
        netLoanIncome: Money,
        avgLoanPortfolio: Money,
        financialCostOfDeposits: Money,
        avgSavingsDeposits: Money,
        operatingExpenses: Money,
        avgTotalAssets: Money,
        netIncome: Money,
        liquidAssets: Money,
        shortTermPayables: Money,
        liquidityReserves: Money,
    ): PearlsRatios {
        fun pct(num: Money, den: Money): FixedDecimal {
            if (den.isZero()) return FixedDecimal.ZERO
            return FixedDecimal.fromMoney(num).times(HUNDRED).divide(FixedDecimal.fromMoney(den), 2, RoundingMode.HALF_UP)
        }
        val p1 = pct(allowanceForLoanLoss, delinquentGt12m)
        val netAllowanceRemaining = (allowanceForLoanLoss - delinquentGt12m).let { if (it.isNegative()) Money(0L, it.currency) else it }
        val p2 = pct(netAllowanceRemaining, delinquent1To12m)
        val e1 = pct(netLoans, totalAssets)
        val e5 = pct(savingsDeposits, totalAssets)
        val e6 = pct(externalCredit, totalAssets)
        val e9 = pct(institutionalCapital, totalAssets)
        val a1 = pct(delinquent1To12m + delinquentGt12m, netLoans)
        val a2 = pct(nonEarningAssets, totalAssets)
        val r1 = pct(netLoanIncome, avgLoanPortfolio)
        val r5 = pct(financialCostOfDeposits, avgSavingsDeposits)
        val r7 = pct(operatingExpenses, avgTotalAssets)
        val r9 = pct(netIncome, avgTotalAssets)
        val l1 = pct(liquidAssets - shortTermPayables, savingsDeposits)
        val l2 = pct(liquidityReserves, savingsDeposits)
        val s1 = pct(totalAssets - prevTotalAssets, prevTotalAssets)

        return PearlsRatios(p1, p2, e1, e5, e6, e9, a1, a2, r1, r5, r7, r9, l1, l2, s1)
    }
}
