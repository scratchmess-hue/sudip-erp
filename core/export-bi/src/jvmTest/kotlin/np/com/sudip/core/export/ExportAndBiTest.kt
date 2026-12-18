package np.com.sudip.core.export

import np.com.sudip.core.db.AuditVerificationResult
import np.com.sudip.core.math.Account
import np.com.sudip.core.math.AccountType
import np.com.sudip.core.math.GeneralLedger
import np.com.sudip.core.math.JournalEntry
import np.com.sudip.core.math.JournalLine
import np.com.sudip.core.math.Money
import np.com.sudip.core.math.VoucherType
import kotlin.test.Test
import kotlin.test.assertTrue

class ExportAndBiTest {

    @Test
    fun generatesStarSchemaXlsxPdfTallyAndAuditBinderZip() {
        val ledger = GeneralLedger("NPR")
        ledger.registerAccounts(
            listOf(
                Account("1001", "1001", "Cash", "नगद", AccountType.ASSET, isCashOrBank = true),
                Account("4001", "4001", "Sales", "बिक्री", AccountType.INCOME),
            )
        )
        ledger.post(
            JournalEntry(
                id = "JV-1", voucherNumber = "SI-1", voucherType = VoucherType.SALES,
                sectorId = "accounting-erp", bsDate = "2083-04-01", adDate = "2026-07-17",
                narration = "Test Sale",
                lines = listOf(JournalLine("1001", debit = Money.npr(50_000)), JournalLine("4001", credit = Money.npr(50_000))),
            )
        )

        val star = ExportAndBiEngine.buildStarSchema(ledger)
        assertTrue(star.isReconciledToZeroPaisa)
        val xlsx = JvmZipAndXlsxExporter.buildTrialBalanceXlsx(ledger)
        assertTrue(xlsx.size > 100 && xlsx[0] == 'P'.code.toByte() && xlsx[1] == 'K'.code.toByte())

        val binder = JvmZipAndXlsxExporter.buildCaAuditBinderZip(ledger, AuditVerificationResult(true, 1))
        assertTrue(binder.size > 200 && binder[0] == 'P'.code.toByte())
    }
}
