package np.com.sudip.android

import android.app.Activity
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import np.com.sudip.core.db.AuditLogRow
import np.com.sudip.core.db.AuditTrailService
import np.com.sudip.core.db.InMemorySqlDriver
import np.com.sudip.core.db.Sha256
import np.com.sudip.core.db.SudipDatabase
import np.com.sudip.core.db.UserRole
import np.com.sudip.core.math.JournalLine
import np.com.sudip.core.math.Money
import np.com.sudip.core.math.NepalTaxDepreciationPool
import np.com.sudip.core.math.VatRate
import np.com.sudip.core.math.VoucherType
import np.com.sudip.core.ui.AppLensMode
import np.com.sudip.core.ui.CompanyProfile
import np.com.sudip.core.ui.SudipStore
import np.com.sudip.sector.accounting.PaymentMode
import np.com.sudip.sector.accounting.StandardNepalChartOfAccounts
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

class MainActivity : Activity() {
    private val store = SudipStore()
    private val db = SudipDatabase(InMemorySqlDriver().also { SudipDatabase.Schema.create(it) })
    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private var tamperDetectedOnDisk: Boolean = false
    private var tamperDetail: String = ""

    private lateinit var stateFile: File
    private lateinit var sealFile: File
    private lateinit var auditFile: File

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        window.statusBarColor = Color.parseColor("#8B1E24")

        stateFile = File(filesDir, "sudip_ledger_state.json")
        sealFile = File(filesDir, "sudip_ledger_seal.sha256")
        auditFile = File(filesDir, "sudip_audit_chain.json")

        loadPersistedStateAndVerifySeal()

        val webView = WebView(this)
        val settings: WebSettings = webView.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.allowFileAccess = true

        webView.webViewClient = WebViewClient()
        webView.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?,
            ): Boolean {
                this@MainActivity.filePathCallback?.onReceiveValue(null)
                this@MainActivity.filePathCallback = filePathCallback
                val intent = fileChooserParams?.createIntent() ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                }
                @Suppress("DEPRECATION")
                startActivityForResult(intent, 1001)
                return true
            }
        }
        webView.addJavascriptInterface(SudipAndroidBridge(), "SudipBridge")
        webView.loadUrl("file:///android_asset/sudip_mobile_ui.html")
        setContentView(webView)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == 1001) {
            val result = WebChromeClient.FileChooserParams.parseResult(resultCode, data)
            filePathCallback?.onReceiveValue(result)
            filePathCallback = null
        } else {
            super.onActivityResult(requestCode, resultCode, data)
        }
    }

    private fun savePersistedState() {
        val snapshotJson = store.exportEncryptedBackup("sudip-device-seal-key-v1")
        stateFile.writeText(snapshotJson)
        val seal = Sha256.sha256Hex(snapshotJson)
        sealFile.writeText(seal)

        val logs = db.sudipDatabaseQueries.selectAllAuditLogs().executeAsList()
        val arr = JSONArray()
        for (row in logs) {
            arr.put(
                JSONObject().apply {
                    put("seq_no", row.seq_no)
                    put("timestamp_utc", row.timestamp_utc)
                    put("bs_date", row.bs_date)
                    put("user_id", row.user_id)
                    put("role", row.role)
                    put("sector_id", row.sector_id)
                    put("entity_type", row.entity_type)
                    put("entity_id", row.entity_id)
                    put("action", row.action)
                    put("payload_json", row.payload_json)
                    put("prev_hash", row.prev_hash)
                    put("entry_hash", row.entry_hash)
                }
            )
        }
        val auditText = arr.toString()
        auditFile.writeText(auditText)
        tamperDetectedOnDisk = false
        tamperDetail = ""
    }

    private fun loadPersistedStateAndVerifySeal() {
        if (stateFile.exists() && sealFile.exists()) {
            try {
                val raw = stateFile.readText()
                val expectedSeal = sealFile.readText().trim()
                val actualSeal = Sha256.sha256Hex(raw)
                if (expectedSeal != actualSeal) {
                    tamperDetectedOnDisk = true
                    tamperDetail = "Disk state SHA-256 mismatch!"
                }
                store.importEncryptedBackup(raw, "sudip-device-seal-key-v1")
            } catch (t: Throwable) {
                tamperDetectedOnDisk = true
                tamperDetail = t.message ?: "Disk tamper or corruption detected"
            }
        }
        if (auditFile.exists()) {
            try {
                val arr = JSONArray(auditFile.readText())
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    db.sudipDatabaseQueries.insertAuditLog(
                        timestamp_utc = o.getString("timestamp_utc"),
                        bs_date = o.getString("bs_date"),
                        user_id = o.getString("user_id"),
                        role = o.getString("role"),
                        sector_id = o.getString("sector_id"),
                        entity_type = o.getString("entity_type"),
                        entity_id = o.getString("entity_id"),
                        action = o.getString("action"),
                        payload_json = o.getString("payload_json"),
                        prev_hash = o.getString("prev_hash"),
                        entry_hash = o.getString("entry_hash"),
                    )
                }
            } catch (t: Throwable) {
                tamperDetectedOnDisk = true
                tamperDetail = t.message ?: "Audit log load error"
            }
        }
    }

    inner class SudipAndroidBridge {

        private fun esc(s: String): String =
            s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "")

        @JavascriptInterface
        fun getStateJson(): String {
            val tb = store.trialBalance()
            val pnl = store.profitAndLoss()
            val bs = store.balanceSheet()
            val star = store.starSchema()
            val (dups, benford, forecast) = store.runLocalAiAudit()
            val isSimple = store.lensMode == AppLensMode.SIMPLE_GUIDED
            val modeLabel = if (isSimple) store.t("mode.simple") else store.t("mode.pro")
            val healthSentence = store.t("health.safe_profit", "profit" to store.formatMoney(pnl.netProfit))

            val sectorsJson = store.allSectors.joinToString(",") { sec ->
                val enabled = sec.id in store.activeSectors
                """{"id":"${sec.id}","title":"${esc(store.t(sec.titleKey))}","enabled":$enabled}"""
            }

            val accountsJson = StandardNepalChartOfAccounts.ALL.joinToString(",") { a ->
                """{"id":"${a.id}","code":"${a.code}","name":"${esc(a.nameEn)}","type":"${a.type.name}"}"""
            }

            val vouchersJson = store.ledger.allEntries().reversed().take(30).joinToString(",") { e ->
                """{"no":"${esc(e.voucherNumber)}","type":"${e.voucherType.name}","sector":"${esc(e.sectorId)}","bsDate":"${esc(e.bsDate)}","narration":"${esc(e.narration)}","amount":"${esc(store.formatMoney(e.totalDebit()))}"}"""
            }

            val tbRowsJson = tb.rows.joinToString(",") { r ->
                """{"code":"${r.account.code}","name":"${esc(r.account.nameEn)}","dr":"${esc(store.formatMoney(r.debitTotal))}","cr":"${esc(store.formatMoney(r.creditTotal))}","netDr":"${esc(store.formatMoney(r.netDebit))}","netCr":"${esc(store.formatMoney(r.netCredit))}"}"""
            }

            val sectorTotals = linkedMapOf<String, Long>()
            for (e in store.ledger.allEntries()) {
                sectorTotals[e.sectorId] = (sectorTotals[e.sectorId] ?: 0L) + e.totalDebit().paisa
            }
            val sectorChartJson = sectorTotals.entries.joinToString(",") { (sid, paisa) ->
                """{"sector":"$sid","paisa":$paisa,"formatted":"${esc(store.formatMoney(Money(paisa, "NPR")))}"}"""
            }

            val p = store.companyProfile
            val profileJson = """{"companyName":"${esc(p.companyName)}","panVatNo":"${esc(p.panVatNo)}","address":"${esc(p.address)}","phone":"${esc(p.phone)}","signatoryName":"${esc(p.signatoryName)}","footerNote":"${esc(p.footerNote)}","hasLogo":${p.logoBase64.isNotBlank()},"logoBase64":"${esc(p.logoBase64)}"}"""

            return """
                {
                  "appTitle": "${esc(store.t("app.title"))}",
                  "localeCode": "${store.localeCode}",
                  "isSimple": $isSimple,
                  "modeLabel": "${esc(modeLabel)}",
                  "entriesCount": ${store.ledger.allEntries().size},
                  "healthSentence": "${esc(healthSentence)}",
                  "assetsFormatted": "${esc(store.formatMoney(bs.totalAssets))}",
                  "assetsPaisa": ${bs.totalAssets.paisa},
                  "liabEqFormatted": "${esc(store.formatMoney(bs.totalLiabilities + bs.totalEquityIncludingProfit))}",
                  "liabilitiesFormatted": "${esc(store.formatMoney(bs.totalLiabilities))}",
                  "liabilitiesPaisa": ${bs.totalLiabilities.paisa},
                  "equityPaisa": ${bs.totalEquityIncludingProfit.paisa},
                  "incomeFormatted": "${esc(store.formatMoney(pnl.totalIncome))}",
                  "incomePaisa": ${pnl.totalIncome.paisa},
                  "expenseFormatted": "${esc(store.formatMoney(pnl.totalExpense))}",
                  "expensePaisa": ${pnl.totalExpense.paisa},
                  "profitFormatted": "${esc(store.formatMoney(pnl.netProfit))}",
                  "profitPaisa": ${pnl.netProfit.paisa},
                  "totalDrFormatted": "${esc(store.formatMoney(tb.totalDebits))}",
                  "totalCrFormatted": "${esc(store.formatMoney(tb.totalCredits))}",
                  "isBalanced": ${bs.isBalanced},
                  "isTbBalanced": ${tb.isBalanced},
                  "benfordChiSq": "${benford.chiSquared.toPlainString()}",
                  "dupCount": ${dups.size},
                  "forecast30d": "${esc(store.formatMoney(forecast.forecast30Days))}",
                  "forecast30dPaisa": ${forecast.forecast30Days.paisa},
                  "forecast60d": "${esc(store.formatMoney(forecast.forecast60Days))}",
                  "forecast60dPaisa": ${forecast.forecast60Days.paisa},
                  "forecast90d": "${esc(store.formatMoney(forecast.forecast90Days))}",
                  "forecast90dPaisa": ${forecast.forecast90Days.paisa},
                  "starRows": ${star.factGlEntries.size},
                  "tamperDetected": $tamperDetectedOnDisk,
                  "tamperDetail": "${esc(tamperDetail)}",
                  "profile": $profileJson,
                  "labels": {
                    "moneyIn": "${esc(store.t("action.money_in"))}",
                    "moneyOut": "${esc(store.t("action.money_out"))}",
                    "makeBill": "${esc(store.t("action.make_bill"))}",
                    "whoOwesMe": "${esc(store.t("action.who_owes_me"))}",
                    "whoIOwe": "${esc(store.t("action.who_i_owe"))}",
                    "myStock": "${esc(store.t("action.my_stock"))}",
                    "myStaff": "${esc(store.t("action.my_staff"))}",
                    "businessHealth": "${esc(store.t("action.business_health"))}",
                    "verifyIntegrity": "${esc(store.t("audit.verify"))}"
                  },
                  "accounts": [$accountsJson],
                  "sectors": [$sectorsJson],
                  "recentVouchers": [$vouchersJson],
                  "tbRows": [$tbRowsJson],
                  "sectorChart": [$sectorChartJson]
                }
            """.trimIndent()
        }

        @JavascriptInterface
        fun updateCompanyProfile(
            companyName: String,
            panVatNo: String,
            address: String,
            phone: String,
            signatoryName: String,
            footerNote: String,
            logoBase64: String,
        ): String {
            store.companyProfile = CompanyProfile(
                companyName = companyName.ifBlank { "SUDIP Ledger Books" },
                panVatNo = panVatNo,
                address = address,
                phone = phone,
                signatoryName = signatoryName.ifBlank { "Authorized Signatory" },
                footerNote = footerNote,
                logoBase64 = if (logoBase64 == "__KEEP__") store.companyProfile.logoBase64 else logoBase64,
            )
            savePersistedState()
            return "Saved Firm Profile & Branding (${store.companyProfile.companyName})"
        }

        @JavascriptInterface
        fun cycleLocale() {
            store.localeCode = when (store.localeCode) {
                "en-US" -> "ne-NP"
                "ne-NP" -> "hi-IN"
                "hi-IN" -> "new-NP"
                else -> "en-US"
            }
            store.useDevanagariDigits = store.localeCode == "ne-NP"
        }

        @JavascriptInterface
        fun toggleLens() {
            store.lensMode = if (store.lensMode == AppLensMode.SIMPLE_GUIDED) {
                AppLensMode.PRO_AUDITOR
            } else {
                AppLensMode.SIMPLE_GUIDED
            }
        }

        @JavascriptInterface
        fun toggleSector(id: String) {
            store.toggleSector(id)
            savePersistedState()
        }

        @JavascriptInterface
        fun postCustomVoucher(
            voucherNo: String,
            voucherTypeStr: String,
            sectorId: String,
            bsDate: String,
            narration: String,
            linesJson: String,
        ): String {
            return try {
                val arr = JSONArray(linesJson)
                val lines = (0 until arr.length()).map { idx ->
                    val obj = arr.getJSONObject(idx)
                    val dr = Money.parse(obj.optString("debit", "0").ifBlank { "0" }, "NPR")
                    val cr = Money.parse(obj.optString("credit", "0").ifBlank { "0" }, "NPR")
                    JournalLine(
                        accountId = obj.getString("accountId"),
                        debit = dr,
                        credit = cr,
                        narration = obj.optString("narration", "").ifBlank { narration },
                    )
                }
                val vType = VoucherType.valueOf(voucherTypeStr)
                val entry = store.postDoubleEntryVoucher(voucherNo, vType, sectorId, bsDate, narration, lines)
                AuditTrailService.appendEvent(
                    db, "2026-12-19T00:45:00Z", bsDate, "accountant", UserRole.ACCOUNTANT,
                    sectorId, "JournalEntry", entry.id, "POST", """{"voucher":"${esc(entry.voucherNumber)}","paisa":${entry.totalDebit().paisa}}"""
                )
                savePersistedState()
                """{"ok":true,"message":"Posted ${esc(entry.voucherNumber)} (${esc(store.formatMoney(entry.totalDebit()))}) to General Ledger"}"""
            } catch (t: Throwable) {
                """{"ok":false,"message":"${esc(t.message ?: "Validation error")}"}"""
            }
        }

        @JavascriptInterface
        fun calculateTaxInvoice(
            invoiceNo: String,
            partyId: String,
            partyPan: String,
            bsDate: String,
            paymentModeStr: String,
            vatRateStr: String,
            qty: Long,
            unitPrice: String,
            currency: String,
            nrbRate: String,
            postToLedger: Boolean,
        ): String {
            return try {
                val (vat, cbms) = store.previewOrPostTaxInvoice(
                    invoiceNo, partyId, partyPan, bsDate,
                    PaymentMode.valueOf(paymentModeStr), VatRate.valueOf(vatRateStr),
                    qty, unitPrice, currency, nrbRate, postToLedger,
                )
                if (postToLedger) {
                    AuditTrailService.appendEvent(
                        db, "2026-12-19T00:45:10Z", bsDate, "accountant", UserRole.ACCOUNTANT,
                        "accounting-erp", "TaxInvoice", invoiceNo, "POST", """{"total":"${vat.totalInvoiceAmount.toMajorString()}"}"""
                    )
                    savePersistedState()
                }
                """{"ok":true,"posted":$postToLedger,"taxable":"${esc(store.formatMoney(vat.taxableAmount))}","grossVat":"${esc(store.formatMoney(vat.grossVat))}","discount":"${esc(store.formatMoney(vat.digitalPaymentDiscount))}","netVat":"${esc(store.formatMoney(vat.netVatPayable))}","total":"${esc(store.formatMoney(vat.totalInvoiceAmount))}","cbmsJson":"${esc(store.accounting.serializeCbmsJson(cbms))}"}"""
            } catch (t: Throwable) {
                """{"ok":false,"message":"${esc(t.message ?: "Invalid invoice input")}"}"""
            }
        }

        @JavascriptInterface
        fun calculatePayroll(
            voucherNo: String,
            employeeId: String,
            bsDate: String,
            monthlyBasic: String,
            monthlyAllowance: String,
            isSsf: Boolean,
            isFemale: Boolean,
            lifeIns: String,
            healthIns: String,
            tuition: String,
            postToLedger: Boolean,
        ): String {
            return try {
                val res = store.previewOrPostPayroll(
                    voucherNo, employeeId, bsDate, monthlyBasic, monthlyAllowance,
                    isSsf, isFemale, lifeIns, healthIns, tuition, postToLedger,
                )
                if (postToLedger) {
                    AuditTrailService.appendEvent(
                        db, "2026-12-19T00:45:20Z", bsDate, "accountant", UserRole.ACCOUNTANT,
                        "accounting-erp", "Payroll", voucherNo, "POST", """{"annualTax":"${res.netAnnualTax.toMajorString()}"}"""
                    )
                    savePersistedState()
                }
                """{"ok":true,"posted":$postToLedger,"annualGross":"${esc(store.formatMoney(res.annualGrossIncome))}","ssfEmp":"${esc(store.formatMoney(res.ssfEmployee11Pct))}","ssfEr":"${esc(store.formatMoney(res.ssfEmployer20Pct))}","ssfTotal":"${esc(store.formatMoney(res.ssfTotal31Pct))}","taxable":"${esc(store.formatMoney(res.taxableIncome))}","sst1":"${esc(store.formatMoney(res.slab1Sst1Pct))}","tax10":"${esc(store.formatMoney(res.slab2Tax10Pct))}","tax20":"${esc(store.formatMoney(res.slab3Tax20Pct))}","tax27":"${esc(store.formatMoney(res.slab4Tax27Pct))}","tax29":"${esc(store.formatMoney(res.slab5Tax29Pct))}","femaleCredit":"${esc(store.formatMoney(res.femaleTaxCredit10Pct))}","netAnnualTax":"${esc(store.formatMoney(res.netAnnualTax))}","monthlyTds":"${esc(store.formatMoney(res.monthlyTds))}","monthlyTakeHome":"${esc(store.formatMoney(res.monthlyNetTakeHome))}"}"""
            } catch (t: Throwable) {
                """{"ok":false,"message":"${esc(t.message ?: "Invalid payroll input")}"}"""
            }
        }

        @JavascriptInterface
        fun calculatePoolDep(
            poolStr: String,
            openingWdv: String,
            addSp: String,
            addMc: String,
            addBa: String,
            disposal: String,
        ): String {
            return try {
                val r = store.calculatePoolDepreciation(
                    NepalTaxDepreciationPool.valueOf(poolStr),
                    openingWdv, addSp, addMc, addBa, disposal,
                )
                """{"ok":true,"absorbed":"${esc(store.formatMoney(r.absorbedAdditions))}","unabsorbed":"${esc(store.formatMoney(r.unabsorbedAdditionsNextYear))}","base":"${esc(store.formatMoney(r.depreciationBase))}","expense":"${esc(store.formatMoney(r.depreciationExpense))}","closingCarried":"${esc(store.formatMoney(r.closingWdvCarriedForward))}"}"""
            } catch (t: Throwable) {
                """{"ok":false,"message":"${esc(t.message ?: "Invalid depreciation input")}"}"""
            }
        }

        @JavascriptInterface
        fun calculateLoanEmi(principal: String, ratePct: String, months: Int): String {
            return try {
                val s = store.calculateEmi(principal, ratePct, months)
                val rows = s.installments.take(24).joinToString(",") { i ->
                    """{"p":${i.period},"emi":"${esc(store.formatMoney(i.emiAmount))}","prin":"${esc(store.formatMoney(i.principalPaid))}","int":"${esc(store.formatMoney(i.interestPaid))}","bal":"${esc(store.formatMoney(i.closingBalance))}"}"""
                }
                """{"ok":true,"emi":"${esc(store.formatMoney(s.monthlyEmi))}","totalInterest":"${esc(store.formatMoney(s.totalInterest))}","totalPayable":"${esc(store.formatMoney(s.totalPayable))}","rows":[$rows]}"""
            } catch (t: Throwable) {
                """{"ok":false,"message":"${esc(t.message ?: "Invalid EMI input")}"}"""
            }
        }

        @JavascriptInterface
        fun calculateCustoms(
            declNo: String,
            supplierId: String,
            bsDate: String,
            cif: String,
            customsPct: String,
            excisePct: String,
            freight: String,
            units: Long,
            postToLedger: Boolean,
        ): String {
            return try {
                val r = store.calculateCustomsLandedCost(declNo, supplierId, bsDate, cif, customsPct, excisePct, freight, units, postToLedger)
                if (postToLedger) savePersistedState()
                """{"ok":true,"posted":$postToLedger,"customsDuty":"${esc(store.formatMoney(r.customsDuty))}","excise":"${esc(store.formatMoney(r.exciseDuty))}","landedExclVat":"${esc(store.formatMoney(r.totalLandedCostExclVat))}","vat13":"${esc(store.formatMoney(r.vat13Pct))}","perUnit":"${esc(store.formatMoney(r.perUnitLandedCostExclVat))}"}"""
            } catch (t: Throwable) {
                """{"ok":false,"message":"${esc(t.message ?: "Invalid customs input")}"}"""
            }
        }

        @JavascriptInterface
        fun exportCsvPreview(): String = store.exportCsvReport()

        @JavascriptInterface
        fun exportTallyPreview(): String = store.exportTallyXmlReport()

        @JavascriptInterface
        fun exportFormattedHtmlReport(): String {
            val html = store.buildFormattedReportHtml()
            val outFile = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "SUDIP_Financial_Report.html",
            )
            return try {
                outFile.writeText(html)
                "Saved formatted HTML report to Downloads/SUDIP_Financial_Report.html"
            } catch (_: Throwable) {
                val priv = File(filesDir, "SUDIP_Financial_Report.html")
                priv.writeText(html)
                "Saved formatted HTML report to ${priv.absolutePath}"
            }
        }

        @JavascriptInterface
        fun exportFormattedA4Pdf(): String {
            return try {
                val doc = PdfDocument()
                val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
                val page = doc.startPage(pageInfo)
                val canvas: Canvas = page.canvas

                val p = store.companyProfile
                val headerPaint = Paint().apply { color = Color.parseColor("#8B1E24"); textSize = 18f; isFakeBoldText = true }
                val subPaint = Paint().apply { color = Color.DKGRAY; textSize = 10f }
                val secPaint = Paint().apply { color = Color.parseColor("#0F2D52"); textSize = 12f; isFakeBoldText = true }
                val textPaint = Paint().apply { color = Color.BLACK; textSize = 10f }
                val linePaint = Paint().apply { color = Color.parseColor("#8B1E24"); strokeWidth = 2f }

                // Optional custom logo
                if (p.logoBase64.contains(",")) {
                    try {
                        val b64 = p.logoBase64.substringAfter(",")
                        val bytes = Base64.decode(b64, Base64.DEFAULT)
                        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        if (bmp != null) {
                            canvas.drawBitmap(bmp, null, RectF(465f, 28f, 555f, 82f), null)
                        }
                    } catch (_: Throwable) {}
                }

                canvas.drawText(p.companyName, 40f, 50f, headerPaint)
                canvas.drawText("${p.address} | PAN/VAT: ${p.panVatNo.ifBlank { "N/A" }} | Tel: ${p.phone.ifBlank { "N/A" }}", 40f, 68f, subPaint)
                canvas.drawText("Fiscal Year: 2083/84 BS | Currency: ${store.ledger.currency}", 40f, 82f, subPaint)
                canvas.drawLine(40f, 92f, 555f, 92f, linePaint)

                var y = 116f
                val tb = store.trialBalance()
                val pnl = store.profitAndLoss()
                val bs = store.balanceSheet()

                canvas.drawText("1. NAS / NFRS Trial Balance", 40f, y, secPaint); y += 18f
                canvas.drawText("Account", 40f, y, secPaint)
                canvas.drawText("Debit", 340f, y, secPaint)
                canvas.drawText("Credit", 455f, y, secPaint); y += 14f

                for (r in tb.rows.take(18)) {
                    canvas.drawText("${r.account.code} ${r.account.nameEn}".take(42), 40f, y, textPaint)
                    canvas.drawText(store.formatMoney(r.debitTotal), 340f, y, textPaint)
                    canvas.drawText(store.formatMoney(r.creditTotal), 455f, y, textPaint)
                    y += 14f
                }
                y += 6f
                canvas.drawText("TOTAL (Balanced: ${tb.isBalanced})", 40f, y, secPaint)
                canvas.drawText(store.formatMoney(tb.totalDebits), 340f, y, secPaint)
                canvas.drawText(store.formatMoney(tb.totalCredits), 455f, y, secPaint); y += 26f

                canvas.drawText("2. P&L & Balance Sheet Summary", 40f, y, secPaint); y += 16f
                canvas.drawText("Total Income: ${store.formatMoney(pnl.totalIncome)}   |   Total Expense: ${store.formatMoney(pnl.totalExpense)}", 40f, y, textPaint); y += 15f
                canvas.drawText("Net Profit / (Loss): ${store.formatMoney(pnl.netProfit)}", 40f, y, secPaint); y += 15f
                canvas.drawText("Total Assets: ${store.formatMoney(bs.totalAssets)}   |   Liab + Equity: ${store.formatMoney(bs.totalLiabilities + bs.totalEquityIncludingProfit)} (Balanced: ${bs.isBalanced})", 40f, y, textPaint); y += 34f

                canvas.drawText("Authorized Signatory: _______________________ (${p.signatoryName})", 40f, y, textPaint); y += 18f
                canvas.drawText(p.footerNote, 40f, y, subPaint)

                doc.finishPage(page)
                val outFile = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "SUDIP_Financial_Report.pdf",
                )
                try {
                    FileOutputStream(outFile).use { doc.writeTo(it) }
                    doc.close()
                    "Exported A4 PDF to Downloads/SUDIP_Financial_Report.pdf"
                } catch (_: Throwable) {
                    val priv = File(filesDir, "SUDIP_Financial_Report.pdf")
                    FileOutputStream(priv).use { doc.writeTo(it) }
                    doc.close()
                    "Exported A4 PDF to ${priv.absolutePath}"
                }
            } catch (t: Throwable) {
                "PDF Export error: ${t.message}"
            }
        }

        @JavascriptInterface
        fun exportEncryptedBackup(passphrase: String): String {
            return try {
                val envJson = store.exportEncryptedBackup(passphrase)
                val outFile = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "SUDIP_Backup.sudipbackup",
                )
                try {
                    outFile.writeText(envJson)
                    """{"ok":true,"message":"Saved encrypted .sudipbackup to Downloads/SUDIP_Backup.sudipbackup","payload":"${esc(envJson)}"}"""
                } catch (_: Throwable) {
                    """{"ok":true,"message":"Encrypted .sudipbackup generated","payload":"${esc(envJson)}"}"""
                }
            } catch (t: Throwable) {
                """{"ok":false,"message":"${esc(t.message ?: "Backup export failed")}"}"""
            }
        }

        @JavascriptInterface
        fun importEncryptedBackup(envelopeJson: String, passphrase: String): String {
            return try {
                val count = store.importEncryptedBackup(envelopeJson, passphrase)
                savePersistedState()
                """{"ok":true,"message":"Restored $count vouchers from encrypted .sudipbackup"}"""
            } catch (t: Throwable) {
                """{"ok":false,"message":"Restore failed (wrong passphrase or corrupted): ${esc(t.message ?: "")}"}"""
            }
        }

        @JavascriptInterface
        fun importCsvVouchers(csvText: String): String {
            return try {
                val count = store.importCsvVouchers(csvText)
                savePersistedState()
                """{"ok":true,"message":"Imported $count balanced voucher(s) from CSV"}"""
            } catch (t: Throwable) {
                """{"ok":false,"message":"CSV Import error: ${esc(t.message ?: "")}"}"""
            }
        }

        @JavascriptInterface
        fun clearLedger(): String {
            store.resetClean()
            savePersistedState()
            return "Ledger cleared cleanly"
        }

        @JavascriptInterface
        fun postSimpleEntry(mode: String, amountStr: String, note: String, isDigital: Boolean): String {
            val money = Money.parse(amountStr.ifBlank { "0" }, "NPR")
            if (mode == "OUT") {
                store.recordSimpleMoneyOut(money, note, isDigital)
            } else {
                store.recordSimpleMoneyIn(money, note, isDigital)
            }
            AuditTrailService.appendEvent(
                db = db,
                timestampUtc = "2026-12-19T00:45:05Z",
                bsDate = "2083-09-04",
                userId = "owner",
                role = UserRole.OWNER,
                sectorId = "accounting-erp",
                entityType = "SimpleVoucher",
                entityId = "SM-${store.ledger.allEntries().size}",
                action = "POST",
                payloadJson = """{"mode":"$mode","paisa":${money.paisa}}""",
            )
            savePersistedState()
            return "Posted ${store.formatMoney(money)} ($note)"
        }

        @JavascriptInterface
        fun simulateTamperTest(): String {
            val logs = db.sudipDatabaseQueries.selectAllAuditLogs().executeAsList()
            if (logs.isEmpty()) return "Post at least 1 voucher first to test tamper detection."
            db.sudipDatabaseQueries.tamperAuditPayloadForTest("""{"tampered":true}""", logs.first().seq_no)
            val res = AuditTrailService.verifyIntegrity(db)
            return "Tamper Test Result: Valid=${res.isValid}, CorruptedSeq=${res.firstCorruptedSeqNo}, Reason=${res.reason}"
        }

        @JavascriptInterface
        fun verifyIntegrity(): String {
            val audit = AuditTrailService.verifyIntegrity(db)
            val tb = store.trialBalance()
            val bs = store.balanceSheet()
            val diskStatus = if (tamperDetectedOnDisk) "DISK TAMPER DETECTED ($tamperDetail)" else "Disk Seal OK"
            return "SHA-256 Chain Valid=${audit.isValid} (${audit.totalEntries} entries) | $diskStatus | TB Balanced=${tb.isBalanced} | BS Balanced=${bs.isBalanced}"
        }
    }
}
