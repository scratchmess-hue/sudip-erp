package np.com.sudip.core.export

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import np.com.sudip.core.math.BalanceSheetReport
import np.com.sudip.core.math.GeneralLedger
import np.com.sudip.core.math.JournalEntry
import np.com.sudip.core.math.Money
import np.com.sudip.core.math.ProfitAndLossReport
import np.com.sudip.core.math.TrialBalanceReport

@Serializable
data class FactGlEntryRow(
    val entryId: String,
    val voucherNumber: String,
    val voucherType: String,
    val sectorId: String,
    val bsDate: String,
    val adDate: String,
    val accountId: String,
    val debitPaisa: Long,
    val creditPaisa: Long,
    val netPaisa: Long,
    val currency: String,
)

@Serializable
data class DimAccountRow(
    val accountId: String,
    val code: String,
    val nameEn: String,
    val nameNe: String,
    val type: String,
)

@Serializable
data class DimSectorRow(
    val sectorId: String,
    val nameEn: String,
    val nameNe: String,
)

@Serializable
data class DimCalendarBsAdRow(
    val bsDate: String,
    val adDate: String,
    val fiscalYear: String,
)

@Serializable
data class EnterpriseStarSchemaBundle(
    val factGlEntries: List<FactGlEntryRow>,
    val dimAccounts: List<DimAccountRow>,
    val dimSectors: List<DimSectorRow>,
    val dimCalendarBsAd: List<DimCalendarBsAdRow>,
    val totalFactDebitPaisa: Long,
    val totalFactCreditPaisa: Long,
) {
    val isReconciledToZeroPaisa: Boolean get() = totalFactDebitPaisa == totalFactCreditPaisa
}

@Serializable
data class OneLakeUploadRequest(
    val url: String,
    val method: String = "PUT",
    val headers: Map<String, String>,
    val bodyNdjson: String,
)

object ExportAndBiEngine {

    private val json = Json { prettyPrint = false }

    fun buildStarSchema(ledger: GeneralLedger): EnterpriseStarSchemaBundle {
        val factRows = mutableListOf<FactGlEntryRow>()
        val dates = linkedSetOf<Pair<String, String>>()
        var sumDr = 0L
        var sumCr = 0L

        for (entry in ledger.allEntries()) {
            if (entry.isMemo) continue
            dates += entry.bsDate to entry.adDate
            for (line in entry.lines) {
                factRows += FactGlEntryRow(
                    entryId = entry.id,
                    voucherNumber = entry.voucherNumber,
                    voucherType = entry.voucherType.name,
                    sectorId = entry.sectorId,
                    bsDate = entry.bsDate,
                    adDate = entry.adDate,
                    accountId = line.accountId,
                    debitPaisa = line.debit.paisa,
                    creditPaisa = line.credit.paisa,
                    netPaisa = Money.safeSubtract(line.debit.paisa, line.credit.paisa),
                    currency = line.debit.currency,
                )
                sumDr = Money.safeAdd(sumDr, line.debit.paisa)
                sumCr = Money.safeAdd(sumCr, line.credit.paisa)
            }
        }

        val dimAccounts = ledger.allAccounts().map {
            DimAccountRow(it.id, it.code, it.nameEn, it.nameNe, it.type.name)
        }
        val dimSectors = listOf(
            DimSectorRow("accounting-erp", "Accounting, ERP, Tax & Payroll", "लेखा, इआरपी, कर र तलब"),
            DimSectorRow("agritech", "AgriTech & Cooperative Supply", "कृषि तथा सहकारी आपूर्ति"),
            DimSectorRow("healthcare", "Healthcare & Rural Tele-Clinic", "स्वास्थ्य तथा ग्रामीण क्लिनिक"),
            DimSectorRow("logistics", "Logistics, Freight & Customs", "ढुवानी, फ्रेट र भन्सार"),
            DimSectorRow("energy-utility", "Hydropower, Microgrid & Utility", "जलविद्युत, माइक्रोग्रिड र उपयोगिता"),
            DimSectorRow("hospitality", "Hospitality, Trekking & Homestay", "होटल, ट्रेकिङ र होमस्टे"),
            DimSectorRow("education", "Education & Vocational Campus", "शिक्षा तथा प्राविधिक क्याम्पस"),
            DimSectorRow("construction", "Civil Construction & BOQ", "निर्माण तथा बीओक्यू"),
            DimSectorRow("cooperative", "Microfinance & Cooperative", "लघुवित्त तथा बचत सहकारी"),
        )
        val dimCal = dates.map { (bs, ad) ->
            val parts = bs.split("-")
            val fy = if (parts.size >= 2) {
                val y = parts[0].toInt()
                val m = parts[1].toInt()
                val start = if (m >= 4) y else y - 1
                "$start/${((start + 1) % 100).toString().padStart(2, '0')}"
            } else "2083/84"
            DimCalendarBsAdRow(bs, ad, fy)
        }

        return EnterpriseStarSchemaBundle(
            factGlEntries = factRows,
            dimAccounts = dimAccounts,
            dimSectors = dimSectors,
            dimCalendarBsAd = dimCal,
            totalFactDebitPaisa = sumDr,
            totalFactCreditPaisa = sumCr,
        )
    }

    fun exportCsv(bundle: EnterpriseStarSchemaBundle): String {
        val sb = StringBuilder()
        sb.appendLine("entry_id,voucher_number,voucher_type,sector_id,bs_date,ad_date,account_id,debit_paisa,credit_paisa,net_paisa,currency")
        for (r in bundle.factGlEntries) {
            sb.appendLine("${r.entryId},${r.voucherNumber},${r.voucherType},${r.sectorId},${r.bsDate},${r.adDate},${r.accountId},${r.debitPaisa},${r.creditPaisa},${r.netPaisa},${r.currency}")
        }
        return sb.toString()
    }

    fun exportBigQueryNdjson(bundle: EnterpriseStarSchemaBundle): String =
        bundle.factGlEntries.joinToString("\n") { json.encodeToString(it) }

    fun buildMicrosoftFabricOneLakeUpload(
        workspaceName: String,
        lakehouseName: String,
        tablePath: String,
        bundle: EnterpriseStarSchemaBundle,
        bearerToken: String,
    ): OneLakeUploadRequest {
        val url = "https://onelake.dfs.fabric.microsoft.com/$workspaceName/$lakehouseName.Lakehouse/Files/sudip/$tablePath.ndjson"
        return OneLakeUploadRequest(
            url = url,
            headers = mapOf(
                "Authorization" to "Bearer $bearerToken",
                "x-ms-blob-type" to "BlockBlob",
                "Content-Type" to "application/x-ndjson",
            ),
            bodyNdjson = exportBigQueryNdjson(bundle),
        )
    }

    fun exportTallyXml(entries: List<JournalEntry>): String {
        val sb = StringBuilder()
        sb.appendLine("<ENVELOPE><HEADER><TALLYREQUEST>Import Data</TALLYREQUEST></HEADER><BODY><IMPORTDATA><REQUESTDATA>")
        for (e in entries) {
            sb.appendLine("<TALLYMESSAGE><VOUCHER VCHTYPE=\"${e.voucherType.name}\" ACTION=\"Create\">")
            sb.appendLine("<DATE>${e.adDate.replace("-", "")}</DATE>")
            sb.appendLine("<VOUCHERNUMBER>${e.voucherNumber}</VOUCHERNUMBER>")
            sb.appendLine("<NARRATION>${e.narration}</NARRATION>")
            for (l in e.lines) {
                val amt = if (l.debit.isPositive()) "-${l.debit.toMajorString()}" else l.credit.toMajorString()
                sb.appendLine("<ALLLEDGERENTRIES.LIST><LEDGERNAME>${l.accountId}</LEDGERNAME><AMOUNT>$amt</AMOUNT></ALLLEDGERENTRIES.LIST>")
            }
            sb.appendLine("</VOUCHER></TALLYMESSAGE>")
        }
        sb.appendLine("</REQUESTDATA></IMPORTDATA></BODY></ENVELOPE>")
        return sb.toString()
    }

    fun buildMinimalA4Pdf(title: String, lines: List<String>): ByteArray {
        val contentLines = buildString {
            append("BT\n/F1 12 Tf\n50 780 Td\n($title) Tj\n0 -22 Td\n/F1 9 Tf\n")
            for (line in lines.take(45)) {
                val safe = line.replace("(", "[").replace(")", "]").replace("\\", "/")
                append("($safe) Tj\n0 -14 Td\n")
            }
            append("ET\n")
        }
        val obj1 = "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n"
        val obj2 = "2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n"
        val obj3 = "3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 4 0 R /Resources << /Font << /F1 5 0 R >> >> >>\nendobj\n"
        val obj4 = "4 0 obj\n<< /Length ${contentLines.length} >>\nstream\n$contentLines\nendstream\nendobj\n"
        val obj5 = "5 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>\nendobj\n"
        val body = "%PDF-1.4\n$obj1$obj2$obj3$obj4$obj5" +
            "xref\n0 6\n0000000000 65535 f \ntrailer\n<< /Size 6 /Root 1 0 R >>\nstartxref\n0\n%%EOF\n"
        return body.encodeToByteArray()
    }

    fun formatTrialBalanceSummary(tb: TrialBalanceReport, pnl: ProfitAndLossReport, bs: BalanceSheetReport): List<String> = listOf(
        "Trial Balance: Dr=${tb.totalDebits.toMajorString()} | Cr=${tb.totalCredits.toMajorString()} | Balanced=${tb.isBalanced}",
        "P&L: Income=${pnl.totalIncome.toMajorString()} | Expense=${pnl.totalExpense.toMajorString()} | NetProfit=${pnl.netProfit.toMajorString()}",
        "Balance Sheet: Assets=${bs.totalAssets.toMajorString()} | Liab+Equity=${(bs.totalLiabilities + bs.totalEquityIncludingProfit).toMajorString()} | Balanced=${bs.isBalanced}",
    )
}
