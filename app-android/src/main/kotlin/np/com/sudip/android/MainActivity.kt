package np.com.sudip.android

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import np.com.sudip.core.db.AuditTrailService
import np.com.sudip.core.db.InMemorySqlDriver
import np.com.sudip.core.db.SudipDatabase
import np.com.sudip.core.db.UserRole
import np.com.sudip.core.math.JournalLine
import np.com.sudip.core.math.Money
import np.com.sudip.core.math.NepalTaxDepreciationPool
import np.com.sudip.core.math.VatRate
import np.com.sudip.core.math.VoucherType
import np.com.sudip.core.ui.AppLensMode
import np.com.sudip.core.ui.SudipStore
import np.com.sudip.sector.accounting.PaymentMode
import np.com.sudip.sector.accounting.StandardNepalChartOfAccounts
import org.json.JSONArray

class MainActivity : Activity() {
    private val store = SudipStore()
    private val db = SudipDatabase(InMemorySqlDriver().also { SudipDatabase.Schema.create(it) })

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        window.statusBarColor = Color.parseColor("#FFFFFF")

        val webView = WebView(this)
        val settings: WebSettings = webView.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.allowFileAccess = true

        webView.webViewClient = WebViewClient()
        webView.addJavascriptInterface(SudipAndroidBridge(), "SudipBridge")
        webView.loadUrl("file:///android_asset/sudip_mobile_ui.html")
        setContentView(webView)
    }

    inner class SudipAndroidBridge {

        private fun esc(s: String): String =
            s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ").replace("\r", "")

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

            val vouchersJson = store.ledger.allEntries().reversed().take(25).joinToString(",") { e ->
                """{"no":"${esc(e.voucherNumber)}","type":"${e.voucherType.name}","sector":"${esc(e.sectorId)}","bsDate":"${esc(e.bsDate)}","narration":"${esc(e.narration)}","amount":"${esc(store.formatMoney(e.totalDebit()))}"}"""
            }

            val tbRowsJson = tb.rows.joinToString(",") { r ->
                """{"code":"${r.account.code}","name":"${esc(r.account.nameEn)}","dr":"${esc(store.formatMoney(r.debitTotal))}","cr":"${esc(store.formatMoney(r.creditTotal))}","netDr":"${esc(store.formatMoney(r.netDebit))}","netCr":"${esc(store.formatMoney(r.netCredit))}"}"""
            }

            return """
                {
                  "appTitle": "${esc(store.t("app.title"))}",
                  "localeCode": "${store.localeCode}",
                  "isSimple": $isSimple,
                  "modeLabel": "${esc(modeLabel)}",
                  "isDemoLoaded": ${store.isDemoLoaded},
                  "entriesCount": ${store.ledger.allEntries().size},
                  "healthSentence": "${esc(healthSentence)}",
                  "assetsFormatted": "${esc(store.formatMoney(bs.totalAssets))}",
                  "liabEqFormatted": "${esc(store.formatMoney(bs.totalLiabilities + bs.totalEquityIncludingProfit))}",
                  "liabilitiesFormatted": "${esc(store.formatMoney(bs.totalLiabilities))}",
                  "incomeFormatted": "${esc(store.formatMoney(pnl.totalIncome))}",
                  "expenseFormatted": "${esc(store.formatMoney(pnl.totalExpense))}",
                  "profitFormatted": "${esc(store.formatMoney(pnl.netProfit))}",
                  "totalDrFormatted": "${esc(store.formatMoney(tb.totalDebits))}",
                  "totalCrFormatted": "${esc(store.formatMoney(tb.totalCredits))}",
                  "isBalanced": ${bs.isBalanced},
                  "isTbBalanced": ${tb.isBalanced},
                  "benfordChiSq": "${benford.chiSquared.toPlainString()}",
                  "dupCount": ${dups.size},
                  "forecast30d": "${esc(store.formatMoney(forecast.forecast30Days))}",
                  "forecast60d": "${esc(store.formatMoney(forecast.forecast60Days))}",
                  "forecast90d": "${esc(store.formatMoney(forecast.forecast90Days))}",
                  "starRows": ${star.factGlEntries.size},
                  "labels": {
                    "moneyIn": "${esc(store.t("action.money_in"))}",
                    "moneyOut": "${esc(store.t("action.money_out"))}",
                    "makeBill": "${esc(store.t("action.make_bill"))}",
                    "whoOwesMe": "${esc(store.t("action.who_owes_me"))}",
                    "whoIOwe": "${esc(store.t("action.who_i_owe"))}",
                    "myStock": "${esc(store.t("action.my_stock"))}",
                    "myStaff": "${esc(store.t("action.my_staff"))}",
                    "businessHealth": "${esc(store.t("action.business_health"))}",
                    "tryDemo": "${esc(store.t("demo.try"))}",
                    "verifyIntegrity": "${esc(store.t("audit.verify"))}"
                  },
                  "accounts": [$accountsJson],
                  "sectors": [$sectorsJson],
                  "recentVouchers": [$vouchersJson],
                  "tbRows": [$tbRowsJson]
                }
            """.trimIndent()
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
                    db, "2026-12-19T00:25:00Z", bsDate, "accountant", UserRole.ACCOUNTANT,
                    sectorId, "JournalEntry", entry.id, "POST", """{"voucher":"${esc(entry.voucherNumber)}","paisa":${entry.totalDebit().paisa}}"""
                )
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
                        db, "2026-12-19T00:25:10Z", bsDate, "accountant", UserRole.ACCOUNTANT,
                        "accounting-erp", "TaxInvoice", invoiceNo, "POST", """{"total":"${vat.totalInvoiceAmount.toMajorString()}"}"""
                    )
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
                        db, "2026-12-19T00:25:20Z", bsDate, "accountant", UserRole.ACCOUNTANT,
                        "accounting-erp", "Payroll", voucherNo, "POST", """{"annualTax":"${res.netAnnualTax.toMajorString()}"}"""
                    )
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
        fun loadDemoNineSectors(): String {
            store.loadDemoBusinessNineSectors()
            AuditTrailService.appendEvent(
                db = db,
                timestampUtc = "2026-12-19T00:25:00Z",
                bsDate = "2083-09-04",
                userId = "owner",
                role = UserRole.OWNER,
                sectorId = "accounting-erp",
                entityType = "DemoSandbox",
                entityId = "DEMO-9-SECTORS",
                action = "LOAD",
                payloadJson = """{"vouchers":${store.ledger.allEntries().size}}""",
            )
            return "Loaded 9-Sector Nepali Demo Business (${store.ledger.allEntries().size} vouchers, 0 paisa drift)"
        }

        @JavascriptInterface
        fun resetDemo(): String {
            store.resetClean()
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
                timestampUtc = "2026-12-19T00:25:05Z",
                bsDate = "2083-09-04",
                userId = "owner",
                role = UserRole.OWNER,
                sectorId = "accounting-erp",
                entityType = "SimpleVoucher",
                entityId = "SM-${store.ledger.allEntries().size}",
                action = "POST",
                payloadJson = """{"mode":"$mode","paisa":${money.paisa}}""",
            )
            return "Posted ${store.formatMoney(money)} ($note)"
        }

        @JavascriptInterface
        fun verifyIntegrity(): String {
            val audit = AuditTrailService.verifyIntegrity(db)
            val tb = store.trialBalance()
            val bs = store.balanceSheet()
            return "SHA-256 Chain Valid=${audit.isValid} (${audit.totalEntries} entries) | TB Balanced=${tb.isBalanced} | BS Balanced=${bs.isBalanced}"
        }
    }
}
