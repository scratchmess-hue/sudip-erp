package np.com.sudip.core.export

import np.com.sudip.core.db.AuditVerificationResult
import np.com.sudip.core.math.GeneralLedger
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object JvmZipAndXlsxExporter {

    /**
     * Generates a valid OOXML .xlsx workbook with real Excel =SUM(...) formulas.
     */
    fun buildTrialBalanceXlsx(ledger: GeneralLedger): ByteArray {
        val tb = ledger.trialBalance()
        val lastRow = tb.rows.size + 1
        val sheetXml = buildString {
            append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")
            append("""<row r="1"><c r="A1" t="inlineStr"><is><t>Code</t></is></c><c r="B1" t="inlineStr"><is><t>Account</t></is></c><c r="C1" t="inlineStr"><is><t>Debit</t></is></c><c r="D1" t="inlineStr"><is><t>Credit</t></is></c></row>""")
            tb.rows.forEachIndexed { idx, row ->
                val r = idx + 2
                append("""<row r="$r">""")
                append("""<c r="A$r" t="inlineStr"><is><t>${row.account.code}</t></is></c>""")
                append("""<c r="B$r" t="inlineStr"><is><t>${row.account.nameEn}</t></is></c>""")
                append("""<c r="C$r"><v>${row.debitTotal.toMajorString()}</v></c>""")
                append("""<c r="D$r"><v>${row.creditTotal.toMajorString()}</v></c>""")
                append("""</row>""")
            }
            val totRow = lastRow + 1
            append("""<row r="$totRow">""")
            append("""<c r="B$totRow" t="inlineStr"><is><t>TOTAL</t></is></c>""")
            append("""<c r="C$totRow"><f>SUM(C2:C$lastRow)</f><v>${tb.totalDebits.toMajorString()}</v></c>""")
            append("""<c r="D$totRow"><f>SUM(D2:D$lastRow)</f><v>${tb.totalCredits.toMajorString()}</v></c>""")
            append("""</row></sheetData></worksheet>""")
        }

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            fun put(name: String, content: String) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
            put("[Content_Types].xml", """<?xml version="1.0" encoding="UTF-8"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/></Types>""")
            put("_rels/.rels", """<?xml version="1.0" encoding="UTF-8"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>""")
            put("xl/workbook.xml", """<?xml version="1.0" encoding="UTF-8"?><workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="TrialBalance" sheetId="1" r:id="rId1"/></sheets></workbook>""")
            put("xl/_rels/workbook.xml.rels", """<?xml version="1.0" encoding="UTF-8"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/></Relationships>""")
            put("xl/worksheets/sheet1.xml", sheetXml)
        }
        return baos.toByteArray()
    }

    /**
     * One-Click CA Audit Binder ZIP containing NAS/NFRS Financials, Trial Balance,
     * General Ledger CSV, XLSX, Tally XML, A4 PDF, and Cryptographic Integrity Certificate.
     */
    fun buildCaAuditBinderZip(
        ledger: GeneralLedger,
        auditResult: AuditVerificationResult,
    ): ByteArray {
        val tb = ledger.trialBalance()
        val pnl = ledger.profitAndLoss()
        val bs = ledger.balanceSheet()
        val star = ExportAndBiEngine.buildStarSchema(ledger)
        val summaryLines = ExportAndBiEngine.formatTrialBalanceSummary(tb, pnl, bs)

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            fun putBytes(name: String, bytes: ByteArray) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(bytes)
                zos.closeEntry()
            }
            putBytes("01_Trial_Balance.xlsx", buildTrialBalanceXlsx(ledger))
            putBytes("02_General_Ledger.csv", ExportAndBiEngine.exportCsv(star).toByteArray(Charsets.UTF_8))
            putBytes("03_Financial_Summary.pdf", ExportAndBiEngine.buildMinimalA4Pdf("SUDIP CA Audit Binder", summaryLines))
            putBytes("04_Tally_Import.xml", ExportAndBiEngine.exportTallyXml(ledger.allEntries()).toByteArray(Charsets.UTF_8))
            putBytes(
                "05_Cryptographic_Integrity_Certificate.txt",
                "SUDIP SHA-256 Audit Chain Verification\nValid: ${auditResult.isValid}\nEntries: ${auditResult.totalEntries}\n".toByteArray(Charsets.UTF_8),
            )
        }
        return baos.toByteArray()
    }
}
