package np.com.sudip.core.math

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MathEngineTest {

    private fun sampleAccounts(): List<Account> = listOf(
        Account("1001", "1001", "Cash in Hand", "नगद", AccountType.ASSET, isCashOrBank = true, isCurrent = true),
        Account("1002", "1002", "Bank Nabil", "नबिल बैंक", AccountType.ASSET, isCashOrBank = true, isCurrent = true),
        Account("1100", "1100", "Accounts Receivable", "आसामी", AccountType.ASSET, isCurrent = true),
        Account("1200", "1200", "Inventory", "स्टक", AccountType.ASSET, isCurrent = true),
        Account("1500", "1500", "Plant & Equipment", "मेसिनरी", AccountType.ASSET, isCurrent = false),
        Account("2001", "2001", "Accounts Payable", "तिर्नुपर्ने", AccountType.LIABILITY, isCurrent = true),
        Account("2100", "2100", "VAT Payable", "भ्याट तिर्नुपर्ने", AccountType.LIABILITY, isCurrent = true),
        Account("2500", "2500", "Term Loan", "ऋण", AccountType.LIABILITY, isCurrent = false),
        Account("3001", "3001", "Share Capital", "पूँजी", AccountType.EQUITY, isCurrent = false),
        Account("4001", "4001", "Sales Revenue", "बिक्री आम्दानी", AccountType.INCOME, isCurrent = true),
        Account("5001", "5001", "COGS", "बिक्री लागत", AccountType.EXPENSE, isCurrent = true),
        Account("5100", "5100", "Operating Expense", "सञ्चालन खर्च", AccountType.EXPENSE, isCurrent = true),
    )

    @Test
    fun propertyTest1200RandomizedJournalEntriesMaintainZeroPaisaDrift() {
        val ledger = GeneralLedger("NPR")
        val accounts = sampleAccounts()
        ledger.registerAccounts(accounts)
        val rng = Random(20830101)

        // Initial capital injection
        ledger.post(
            JournalEntry(
                id = "CAP-1",
                voucherNumber = "JV-0001",
                voucherType = VoucherType.RECEIPT,
                sectorId = "accounting-erp",
                bsDate = "2083-04-01",
                adDate = "2026-07-17",
                narration = "Opening Capital",
                lines = listOf(
                    JournalLine("1002", debit = Money.npr(5_000_000)),
                    JournalLine("3001", credit = Money.npr(5_000_000)),
                ),
            )
        )

        repeat(1200) { idx ->
            val a1 = accounts[rng.nextInt(accounts.size)]
            var a2 = accounts[rng.nextInt(accounts.size)]
            while (a2.id == a1.id) {
                a2 = accounts[rng.nextInt(accounts.size)]
            }
            val amountPaisa = rng.nextLong(100L, 5_000_000L)
            val amt = Money(amountPaisa, "NPR")
            ledger.post(
                JournalEntry(
                    id = "RND-$idx",
                    voucherNumber = "V-$idx",
                    voucherType = VoucherType.JOURNAL,
                    sectorId = "accounting-erp",
                    bsDate = "2083-04-15",
                    adDate = "2026-07-31",
                    narration = "Randomized transaction $idx",
                    lines = listOf(
                        JournalLine(a1.id, debit = amt),
                        JournalLine(a2.id, credit = amt),
                    ),
                )
            )
        }

        val tb = ledger.trialBalance()
        assertTrue(tb.isBalanced, "Trial Balance must be balanced to 0 paisa")
        assertEquals(tb.totalDebits, tb.totalCredits)
        assertEquals(tb.totalNetDebits, tb.totalNetCredits)

        val bs = ledger.balanceSheet()
        assertTrue(bs.isBalanced, "Balance Sheet Assets must equal Liabilities + Equity to 0 paisa")
        assertEquals(bs.totalAssets, bs.totalLiabilities + bs.totalEquityIncludingProfit)
    }

    @Test
    fun proofAVatAndDigitalPaymentDiscount() {
        val standard = TaxAndSectorMathEngine.calculateVat(
            taxableAmount = Money.npr(100_000),
            rate = VatRate.STANDARD_13,
            isDigitalPayment = false,
        )
        assertEquals(Money.npr(13_000), standard.grossVat)
        assertEquals(Money.ZERO_NPR, standard.digitalPaymentDiscount)
        assertEquals(Money.npr(113_000), standard.totalInvoiceAmount)

        val digitalQr = TaxAndSectorMathEngine.calculateVat(
            taxableAmount = Money.npr(100_000),
            rate = VatRate.STANDARD_13,
            isDigitalPayment = true,
        )
        assertEquals(Money.npr(13_000), digitalQr.grossVat)
        assertEquals(Money.npr(1_300), digitalQr.digitalPaymentDiscount)
        assertEquals(Money.npr(11_700), digitalQr.netVatPayable)
        assertEquals(Money.npr(111_700), digitalQr.totalInvoiceAmount)

        val special5 = TaxAndSectorMathEngine.calculateVat(
            taxableAmount = Money.npr(10_000),
            rate = VatRate.SPECIAL_5,
            isDigitalPayment = false,
        )
        assertEquals(Money.npr(500), special5.netVatPayable)
    }

    @Test
    fun proofBNepalFy208384PayrollAndSsf31() {
        // (i) SSF-enrolled male: Basic 1,00,000/mo, Allowance 50,000/mo -> Annual Tax 83,600
        val ssfMale = TaxAndSectorMathEngine.calculateNepalPayrollTax(
            NepalPayrollInput(
                monthlyBasicSalary = Money.npr(100_000),
                monthlyAllowances = Money.npr(50_000),
                isSsfEnrolled = true,
                isFemaleRemunerationCreditEligible = false,
            )
        )
        assertEquals(Money.npr(1_800_000), ssfMale.annualGrossIncome)
        assertEquals(Money.npr(132_000), ssfMale.ssfEmployee11Pct)
        assertEquals(Money.npr(240_000), ssfMale.ssfEmployer20Pct)
        assertEquals(Money.npr(372_000), ssfMale.ssfTotal31Pct)
        assertEquals(Money.npr(1_668_000), ssfMale.taxableIncome)
        assertEquals(Money.ZERO_NPR, ssfMale.slab1Sst1Pct)
        assertEquals(Money.npr(50_000), ssfMale.slab2Tax10Pct)
        assertEquals(Money.npr(33_600), ssfMale.slab3Tax20Pct)
        assertEquals(Money.npr(83_600), ssfMale.netAnnualTax)

        // (ii) Non-SSF employee: 1% SST applies on first 10L
        val nonSsf = TaxAndSectorMathEngine.calculateNepalPayrollTax(
            NepalPayrollInput(
                monthlyBasicSalary = Money.npr(100_000),
                monthlyAllowances = Money.npr(50_000),
                isSsfEnrolled = false,
                isFemaleRemunerationCreditEligible = false,
            )
        )
        assertEquals(Money.npr(10_000), nonSsf.slab1Sst1Pct)
        assertEquals(Money.npr(50_000), nonSsf.slab2Tax10Pct)
        assertEquals(Money.npr(60_000), nonSsf.slab3Tax20Pct)
        assertEquals(Money.npr(120_000), nonSsf.netAnnualTax)

        // (iii) Female remuneration employee with SSF: 10% tax credit applied
        val ssfFemale = TaxAndSectorMathEngine.calculateNepalPayrollTax(
            NepalPayrollInput(
                monthlyBasicSalary = Money.npr(100_000),
                monthlyAllowances = Money.npr(50_000),
                isSsfEnrolled = true,
                isFemaleRemunerationCreditEligible = true,
            )
        )
        assertEquals(Money.npr(8_360), ssfFemale.femaleTaxCredit10Pct)
        assertEquals(Money.npr(75_240), ssfFemale.netAnnualTax)
    }

    @Test
    fun proofCNepalPoolBDepreciationAndReducingBalanceEmi() {
        val dep = DepreciationAndFinancingEngine.nepalPoolDepreciation(
            pool = NepalTaxDepreciationPool.POOL_B,
            openingWdv = Money.npr(400_000),
            additions = listOf(
                NepalPoolAddition(Money.npr(120_000), NepalAdditionTranche.SHRAWAN_TO_POUSH), // 120,000 absorbed
                NepalPoolAddition(Money.npr(90_000), NepalAdditionTranche.MAGH_TO_CHAITRA),   // 60,000 absorbed, 30,000 unabsorbed
                NepalPoolAddition(Money.npr(60_000), NepalAdditionTranche.BAISAKH_TO_ASHADH), // 20,000 absorbed, 40,000 unabsorbed
            ),
            disposalProceeds = Money.npr(20_000),
        )
        // Basis = 400,000 + (120,000 + 60,000 + 20,000) - 20,000 = 580,000
        assertEquals(Money.npr(200_000), dep.absorbedAdditions)
        assertEquals(Money.npr(70_000), dep.unabsorbedAdditionsNextYear)
        assertEquals(Money.npr(580_000), dep.depreciationBase)
        // 25% of 580,000 = 145,000
        assertEquals(Money.npr(145_000), dep.depreciationExpense)
        // Closing carried forward = (580,000 - 145,000) + 70,000 = 505,000
        assertEquals(Money.npr(505_000), dep.closingWdvCarriedForward)

        // Reducing balance EMI: 10,00,000 @ 12% p.a. over 12 months
        val emi = DepreciationAndFinancingEngine.reducingBalanceEmiSchedule(
            principal = Money.npr(1_000_000),
            annualRatePercent = FixedDecimal.parse("12"),
            tenureMonths = 12,
        )
        assertEquals(12, emi.installments.size)
        // Exact EMI = 88,848.79
        assertEquals(Money.parse("88848.79"), emi.monthlyEmi)
        val totalPrincipalPaid = Money.sum(emi.installments.map { it.principalPaid }, "NPR")
        assertEquals(Money.npr(1_000_000), totalPrincipalPaid, "Principal repaid must match 10,00,000 to 0 paisa")
        assertEquals(Money.ZERO_NPR, emi.installments.last().closingBalance)
    }

    @Test
    fun proofCEvmNpaProvisionAndPearlsAndIrr() {
        val evm = TaxAndSectorMathEngine.calculateEvm(
            pv = Money.npr(500_000),
            ev = Money.npr(450_000),
            ac = Money.npr(480_000),
            bac = Money.npr(1_000_000),
        )
        assertEquals(Money.npr(-30_000), evm.costVariance)
        assertEquals(Money.npr(-50_000), evm.scheduleVariance)
        assertEquals(FixedDecimal.parse("0.9375"), evm.cpi)
        assertEquals(FixedDecimal.parse("0.9000"), evm.spi)

        val npa = TaxAndSectorMathEngine.calculateCooperativeNpaProvision(
            delinquent1To12Months = Money.npr(200_000),
            delinquentOver12Months = Money.npr(50_000),
        )
        // 35% of 200,000 (70,000) + 100% of 50,000 = 120,000
        assertEquals(Money.npr(120_000), npa)

        val irr = DepreciationAndFinancingEngine.irrPercent(
            listOf(Money.npr(-100_000), Money.npr(60_000), Money.npr(60_000))
        )
        assertTrue(irr > FixedDecimal.parse("13") && irr < FixedDecimal.parse("14"))
    }
}
