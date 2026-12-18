package np.com.sudip.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import np.com.sudip.core.i18n.NumberGroupingStyle
import np.com.sudip.core.math.Money

private val SudipLightColors = lightColorScheme(
    primary = Color(0xFF0B57D0),
    secondary = Color(0xFF006C4C),
    tertiary = Color(0xFFB3261E),
    surface = Color(0xFFF8FAFC),
)

@Composable
fun SudipApp(
    store: SudipStore = remember { SudipStore() },
) {
    var refreshTick by remember { mutableIntStateOf(0) }
    var lensMode by remember { mutableStateOf(store.lensMode) }
    var localeCode by remember { mutableStateOf(store.localeCode) }
    var useDevanagari by remember { mutableStateOf(store.useDevanagariDigits) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var wizardTitleKey by remember { mutableStateOf<String?>(null) }
    var statusBanner by remember { mutableStateOf<String?>(null) }

    fun syncState() {
        store.lensMode = lensMode
        store.localeCode = localeCode
        store.useDevanagariDigits = useDevanagari
        refreshTick++
    }

    MaterialTheme(colorScheme = SudipLightColors) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isExpanded = maxWidth >= 840.dp
            val navItems = if (lensMode == AppLensMode.SIMPLE_GUIDED) {
                listOf("Home", "Sectors", "Health")
            } else {
                listOf("Workspace", "Ledger & Reports", "9 Sectors", "AI & BI Audit")
            }

            Scaffold(
                topBar = {
                    Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = store.t("app.title"),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "BS 2083/84 | ${if (lensMode == AppLensMode.SIMPLE_GUIDED) store.t("mode.simple") else store.t("mode.pro")}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                OutlinedButton(onClick = {
                                    localeCode = when (localeCode) {
                                        "en-US" -> "ne-NP"
                                        "ne-NP" -> "hi-IN"
                                        "hi-IN" -> "new-NP"
                                        else -> "en-US"
                                    }
                                    useDevanagari = localeCode == "ne-NP"
                                    syncState()
                                }) {
                                    Text(localeCode)
                                }
                                Button(onClick = {
                                    lensMode = if (lensMode == AppLensMode.SIMPLE_GUIDED) {
                                        AppLensMode.PRO_AUDITOR
                                    } else {
                                        AppLensMode.SIMPLE_GUIDED
                                    }
                                    selectedTab = 0
                                    syncState()
                                }) {
                                    Text(if (lensMode == AppLensMode.SIMPLE_GUIDED) "Pro Mode" else "Simple Mode")
                                }
                            }
                        }
                    }
                },
                bottomBar = {
                    if (!isExpanded) {
                        NavigationBar {
                            navItems.forEachIndexed { idx, label ->
                                NavigationBarItem(
                                    selected = selectedTab == idx,
                                    onClick = { selectedTab = idx },
                                    icon = { Text("${idx + 1}") },
                                    label = { Text(label) },
                                )
                            }
                        }
                    }
                },
            ) { innerPadding ->
                Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                    if (isExpanded) {
                        NavigationRail {
                            navItems.forEachIndexed { idx, label ->
                                NavigationRailItem(
                                    selected = selectedTab == idx,
                                    onClick = { selectedTab = idx },
                                    icon = { Text("${idx + 1}") },
                                    label = { Text(label) },
                                )
                            }
                        }
                    }

                    // Keyed on refreshTick so UI recomposes deterministically on ledger/language updates
                    val currentTick = refreshTick
                    Column(
                        modifier = Modifier.weight(1f).fillMaxSize().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (statusBanner != null) {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = Color(0xFFE6F4EA)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = statusBanner ?: "",
                                    modifier = Modifier.padding(12.dp),
                                    color = Color(0xFF0D652D),
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }

                        if (wizardTitleKey != null) {
                            SimpleTransactionWizard(
                                title = store.t(wizardTitleKey!!),
                                isMoneyIn = wizardTitleKey == "action.money_in" || wizardTitleKey == "action.make_bill",
                                onCancel = { wizardTitleKey = null },
                                onConfirm = { amountNpr, note, isDigital ->
                                    val money = Money.parse(amountNpr, "NPR")
                                    if (wizardTitleKey == "action.money_out") {
                                        store.recordSimpleMoneyOut(money, note, isDigital)
                                    } else {
                                        store.recordSimpleMoneyIn(money, note, isDigital)
                                    }
                                    statusBanner = "Posted ${store.formatMoney(money)} ($note)"
                                    wizardTitleKey = null
                                    syncState()
                                },
                            )
                        } else if (lensMode == AppLensMode.SIMPLE_GUIDED) {
                            SimpleGuidedWorkspace(
                                store = store,
                                tick = currentTick,
                                selectedTab = selectedTab,
                                onOpenWizard = { wizardTitleKey = it },
                                onLoadDemo = {
                                    store.loadDemoBusinessNineSectors()
                                    statusBanner = "Loaded 9-Sector Nepali Demo Business (0 paisa drift)"
                                    syncState()
                                },
                                onResetDemo = {
                                    store.resetClean()
                                    statusBanner = "Sandbox reset cleanly"
                                    syncState()
                                },
                                onToggleSector = {
                                    store.toggleSector(it)
                                    syncState()
                                },
                            )
                        } else {
                            ProAuditorWorkspace(
                                store = store,
                                tick = currentTick,
                                selectedTab = selectedTab,
                                onLoadDemo = {
                                    store.loadDemoBusinessNineSectors()
                                    statusBanner = "Loaded 9-Sector Demo Business"
                                    syncState()
                                },
                                onToggleSector = {
                                    store.toggleSector(it)
                                    syncState()
                                },
                                onStatus = { statusBanner = it },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SimpleGuidedWorkspace(
    store: SudipStore,
    tick: Int,
    selectedTab: Int,
    onOpenWizard: (String) -> Unit,
    onLoadDemo: () -> Unit,
    onResetDemo: () -> Unit,
    onToggleSector: (String) -> Unit,
) {
    val pnl = remember(tick) { store.profitAndLoss() }
    val bs = remember(tick) { store.balanceSheet() }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (selectedTab == 0) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFE8F0FE)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = store.t("health.safe_profit", "profit" to store.formatMoney(pnl.netProfit)),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = onLoadDemo) {
                                Text(store.t("demo.try"))
                            }
                            if (store.isDemoLoaded) {
                                OutlinedButton(onClick = onResetDemo) {
                                    Text("Reset")
                                }
                            }
                        }
                    }
                }
            }
            val tiles = listOf(
                "action.money_in" to Color(0xFF006C4C),
                "action.money_out" to Color(0xFFB3261E),
                "action.make_bill" to Color(0xFF0B57D0),
                "action.who_owes_me" to Color(0xFF7D5700),
                "action.who_i_owe" to Color(0xFF6750A4),
                "action.my_stock" to Color(0xFF006874),
                "action.my_staff" to Color(0xFF3F51B5),
                "action.business_health" to Color(0xFF2E7D32),
            )
            items(tiles.chunked(2)) { rowTiles ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    rowTiles.forEach { (key, color) ->
                        Button(
                            onClick = { onOpenWizard(key) },
                            colors = ButtonDefaults.buttonColors(containerColor = color),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.weight(1f).heightIn(min = 68.dp),
                        ) {
                            Text(store.t(key), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        } else if (selectedTab == 1) {
            items(store.allSectors) { sec ->
                val enabled = sec.id in store.activeSectors
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(store.t(sec.titleKey), fontWeight = FontWeight.SemiBold)
                        Switch(
                            checked = enabled,
                            enabled = !sec.alwaysActive,
                            onCheckedChange = { onToggleSector(sec.id) },
                        )
                    }
                }
            }
        } else {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Traffic-Light Business Health", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("Assets: ${store.formatMoney(bs.totalAssets)}")
                        Text("Liabilities + Equity: ${store.formatMoney(bs.totalLiabilities + bs.totalEquityIncludingProfit)}")
                        Text("Net Profit: ${store.formatMoney(pnl.netProfit)}")
                        Text("Balance Invariant: ${if (bs.isBalanced) "GREEN (0 paisa drift)" else "RED"}")
                    }
                }
            }
        }
    }
}

@Composable
private fun SimpleTransactionWizard(
    title: String,
    isMoneyIn: Boolean,
    onCancel: () -> Unit,
    onConfirm: (amountNpr: String, note: String, isDigital: Boolean) -> Unit,
) {
    var amount by remember { mutableStateOf("1000") }
    var note by remember { mutableStateOf(if (isMoneyIn) "Customer Sale" else "Shop Expense") }
    var isDigital by remember { mutableStateOf(true) }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            OutlinedTextField(
                value = amount,
                onValueChange = { amount = it },
                label = { Text("Amount (NPR)") },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("Description") },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Switch(checked = isDigital, onCheckedChange = { isDigital = it })
                Text(if (isDigital) "QR / Bank / Wallet (10% VAT Discount Eligible)" else "Cash")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                    Text("Cancel")
                }
                Button(
                    onClick = { onConfirm(amount, note, isDigital) },
                    modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                ) {
                    Text("Save & Post")
                }
            }
        }
    }
}

@Composable
private fun ProAuditorWorkspace(
    store: SudipStore,
    tick: Int,
    selectedTab: Int,
    onLoadDemo: () -> Unit,
    onToggleSector: (String) -> Unit,
    onStatus: (String) -> Unit,
) {
    val tb = remember(tick) { store.trialBalance() }
    val pnl = remember(tick) { store.profitAndLoss() }
    val bs = remember(tick) { store.balanceSheet() }
    val (dups, benford, forecast) = remember(tick) { store.runLocalAiAudit() }
    val star = remember(tick) { store.starSchema() }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        when (selectedTab) {
            0 -> {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onLoadDemo) { Text(store.t("demo.try")) }
                        OutlinedButton(onClick = {
                            onStatus("Ledger Integrity Verified: Balanced=${tb.isBalanced}, BS=${bs.isBalanced}, StarFacts=${star.factGlEntries.size}")
                        }) { Text(store.t("audit.verify")) }
                    }
                }
                item {
                    Text("Posted Vouchers (${store.ledger.allEntries().size})", fontWeight = FontWeight.Bold)
                }
                items(store.ledger.allEntries()) { entry ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${entry.voucherNumber} [${entry.sectorId}]", fontWeight = FontWeight.SemiBold)
                                Text("${entry.bsDate} | ${entry.narration}", style = MaterialTheme.typography.bodySmall)
                            }
                            Text(store.formatMoney(entry.totalDebit()), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            1 -> {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("NAS / NFRS Trial Balance", fontWeight = FontWeight.Bold)
                            Text("Total Debits: ${store.formatMoney(tb.totalDebits)} | Total Credits: ${store.formatMoney(tb.totalCredits)}")
                            Text("Balanced: ${tb.isBalanced}")
                            HorizontalDivider()
                            Text("P&L Net Profit: ${store.formatMoney(pnl.netProfit)}")
                            Text("Balance Sheet Assets: ${store.formatMoney(bs.totalAssets)} | Liab+Eq: ${store.formatMoney(bs.totalLiabilities + bs.totalEquityIncludingProfit)}")
                        }
                    }
                }
                items(tb.rows) { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("${row.account.code} ${row.account.nameEn}", modifier = Modifier.weight(1f))
                        Text("Dr ${store.formatMoney(row.debitTotal)} | Cr ${store.formatMoney(row.creditTotal)}")
                    }
                }
            }
            2 -> {
                items(store.allSectors) { sec ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("${sec.id}: ${store.t(sec.titleKey)}")
                            Switch(
                                checked = sec.id in store.activeSectors,
                                enabled = !sec.alwaysActive,
                                onCheckedChange = { onToggleSector(sec.id) },
                            )
                        }
                    }
                }
            }
            else -> {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("100% Offline Local AI Auditor & BI Star Schema", fontWeight = FontWeight.Bold)
                            Text("Duplicate Voucher Alerts: ${dups.size}")
                            Text("Benford Chi-Squared: ${benford.chiSquared.toPlainString()} (Critical: ${benford.criticalValueP05.toPlainString()})")
                            Text("30-Day Cash Forecast: ${store.formatMoney(forecast.forecast30Days)}")
                            Text("BI Star Schema Rows: ${star.factGlEntries.size} (Reconciled 0 paisa: ${star.isReconciledToZeroPaisa})")
                        }
                    }
                }
            }
        }
    }
}
