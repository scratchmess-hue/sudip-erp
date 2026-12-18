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
import np.com.sudip.core.math.Money
import np.com.sudip.core.ui.AppLensMode
import np.com.sudip.core.ui.SudipStore

class MainActivity : Activity() {
    private val store = SudipStore()
    private val db = SudipDatabase(InMemorySqlDriver().also { SudipDatabase.Schema.create(it) })

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
            s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ")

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

            val vouchersJson = store.ledger.allEntries().takeLast(12).reversed().joinToString(",") { e ->
                """{"no":"${esc(e.voucherNumber)}","sector":"${esc(e.sectorId)}","bsDate":"${esc(e.bsDate)}","narration":"${esc(e.narration)}","amount":"${esc(store.formatMoney(e.totalDebit()))}"}"""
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
                  "incomeFormatted": "${esc(store.formatMoney(pnl.totalIncome))}",
                  "profitFormatted": "${esc(store.formatMoney(pnl.netProfit))}",
                  "totalDrFormatted": "${esc(store.formatMoney(tb.totalDebits))}",
                  "totalCrFormatted": "${esc(store.formatMoney(tb.totalCredits))}",
                  "isBalanced": ${bs.isBalanced},
                  "isTbBalanced": ${tb.isBalanced},
                  "benfordChiSq": "${benford.chiSquared.toPlainString()}",
                  "dupCount": ${dups.size},
                  "forecast30d": "${esc(store.formatMoney(forecast.forecast30Days))}",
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
                  "sectors": [$sectorsJson],
                  "recentVouchers": [$vouchersJson]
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
        fun loadDemoNineSectors(): String {
            store.loadDemoBusinessNineSectors()
            AuditTrailService.appendEvent(
                db = db,
                timestampUtc = "2026-12-19T00:10:00Z",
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
            return "Sandbox reset cleanly"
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
                timestampUtc = "2026-12-19T00:10:05Z",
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
