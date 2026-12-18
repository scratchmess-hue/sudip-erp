package np.com.sudip.core.ui

import np.com.sudip.core.export.ExportAndBiEngine
import np.com.sudip.core.export.JvmZipAndXlsxExporter
import np.com.sudip.core.math.Money
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SudipConsolidationAndUiTest {

    @Test
    fun proofDNineSectorConsolidationAndBiReconciliation() {
        val store = SudipStore()
        store.loadDemoBusinessNineSectors()

        val tb = store.trialBalance()
        val pnl = store.profitAndLoss()
        val bs = store.balanceSheet()
        val star = store.starSchema()

        assertTrue(tb.isBalanced, "9-Sector Consolidated Trial Balance must balance to 0 paisa")
        assertTrue(bs.isBalanced, "9-Sector Balance Sheet must balance to 0 paisa")
        assertTrue(star.isReconciledToZeroPaisa, "BI Star Schema must reconcile to GL to 0 paisa")
        assertEquals(tb.totalDebits.paisa, star.totalFactDebitPaisa)
        assertEquals(tb.totalCredits.paisa, star.totalFactCreditPaisa)
        assertTrue(store.ledger.allEntries().size >= 10, "Must contain entries from all 9 sectors")

        val csv = ExportAndBiEngine.exportCsv(star)
        assertTrue(csv.contains("agritech") && csv.contains("healthcare") && csv.contains("cooperative"))

        val xlsx = JvmZipAndXlsxExporter.buildTrialBalanceXlsx(store.ledger)
        assertTrue(xlsx.isNotEmpty())
        assertTrue(pnl.totalIncome.isPositive())
    }

    @Test
    fun dualLensSimpleToProAndMultilingualFormatting() {
        val store = SudipStore()
        assertEquals(AppLensMode.SIMPLE_GUIDED, store.lensMode)
        assertEquals("Money In", store.t("action.money_in"))

        // Switch to Nepali + Devanagari digits
        store.localeCode = "ne-NP"
        store.useDevanagariDigits = true
        assertEquals("पैसा आयो", store.t("action.money_in"))
        assertEquals("रु. १२,३४,५६७.८९", store.formatMoney(Money.parse("1234567.89")))

        // Simple wizard Money In & Money Out
        store.recordSimpleMoneyIn(Money.npr(50_000), "Morning Cash Sale", isDigital = false)
        store.recordSimpleMoneyOut(Money.npr(12_000), "Shop Rent", isDigital = true)
        assertEquals(Money.npr(38_000), store.profitAndLoss().netProfit)
        assertTrue(store.balanceSheet().isBalanced)

        // Switch to Pro / Auditor Mode
        store.lensMode = AppLensMode.PRO_AUDITOR
        assertEquals("खाता अखण्डता जाँच्नुहोस्", store.t("audit.verify"))

        // Load Demo Business & Reset cleanly
        store.loadDemoBusinessNineSectors()
        assertTrue(store.isDemoLoaded)
        store.resetClean()
        assertFalse(store.isDemoLoaded)
        assertTrue(store.ledger.allEntries().isEmpty())
    }

    @Test
    fun accountantInputsAndFullCalculationsPostToLedger() {
        val store = SudipStore()
        val entry = store.postDoubleEntryVoucher(
            voucherNo = "JV-CA-1",
            voucherType = np.com.sudip.core.math.VoucherType.JOURNAL,
            sectorId = "accounting-erp",
            bsDate = "2083-04-15",
            narration = "Opening Capital",
            lines = listOf(
                np.com.sudip.core.math.JournalLine("1002", debit = Money.npr(500_000)),
                np.com.sudip.core.math.JournalLine("3001", credit = Money.npr(500_000)),
            ),
        )
        assertEquals("2026-07-31", entry.adDate)

        val (vatRes, _) = store.previewOrPostTaxInvoice(
            invoiceNo = "SI-CA-1",
            partyId = "P-1",
            partyPan = "601234567",
            bsDate = "2083-04-16",
            paymentMode = np.com.sudip.sector.accounting.PaymentMode.QR_DIGITAL,
            vatRate = np.com.sudip.core.math.VatRate.STANDARD_13,
            quantity = 1,
            unitPriceMajor = "100000",
            currency = "NPR",
            nrbRateStr = "1.00",
            postToLedger = true,
        )
        assertEquals(Money.npr(111_700), vatRes.totalInvoiceAmount)

        val payRes = store.previewOrPostPayroll(
            voucherNo = "PAY-CA-1",
            employeeId = "EMP-1",
            bsDate = "2083-04-30",
            monthlyBasicMajor = "100000",
            monthlyAllowanceMajor = "50000",
            isSsfEnrolled = true,
            isFemaleCredit = false,
            annualLifeInsuranceMajor = "0",
            annualHealthInsuranceMajor = "0",
            annualChildTuitionMajor = "0",
            postToLedger = true,
        )
        assertEquals(Money.npr(83_600), payRes.netAnnualTax)

        val depRes = store.calculatePoolDepreciation(
            pool = np.com.sudip.core.math.NepalTaxDepreciationPool.POOL_B,
            openingWdvMajor = "400000",
            addShrawanPoushMajor = "120000",
            addMaghChaitraMajor = "90000",
            addBaisakhAshadhMajor = "60000",
            disposalProceedsMajor = "20000",
        )
        assertEquals(Money.npr(145_000), depRes.depreciationExpense)

        val emi = store.calculateEmi("1000000", "12", 12)
        assertEquals(Money.parse("88848.79"), emi.monthlyEmi)

        assertTrue(store.trialBalance().isBalanced)
        assertTrue(store.balanceSheet().isBalanced)
    }
}
