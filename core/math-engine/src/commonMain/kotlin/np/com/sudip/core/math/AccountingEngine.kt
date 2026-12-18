package np.com.sudip.core.math

import kotlinx.serialization.Serializable

@Serializable
enum class AccountType {
    ASSET,
    LIABILITY,
    EQUITY,
    INCOME,
    EXPENSE,
}

@Serializable
enum class VoucherType {
    SALES,
    PURCHASE,
    PAYMENT,
    RECEIPT,
    CONTRA,
    JOURNAL,
    CREDIT_NOTE,
    DEBIT_NOTE,
    MEMO,
    REVERSING_JOURNAL,
}

@Serializable
data class Account(
    val id: String,
    val code: String,
    val nameEn: String,
    val nameNe: String,
    val type: AccountType,
    val parentId: String? = null,
    val isCashOrBank: Boolean = false,
    val isCurrent: Boolean = true,
)

@Serializable
data class JournalLine(
    val accountId: String,
    val debit: Money = Money.ZERO_NPR,
    val credit: Money = Money.ZERO_NPR,
    val costCentreId: String? = null,
    val partyId: String? = null,
    val narration: String = "",
) {
    init {
        require(!debit.isNegative() && !credit.isNegative()) {
            "Debit and Credit must be non-negative: dr=$debit cr=$credit"
        }
        require(!(debit.isPositive() && credit.isPositive())) {
            "A single journal line cannot have both positive debit and credit"
        }
        require(debit.isPositive() || credit.isPositive()) {
            "A journal line must have either positive debit or positive credit"
        }
        require(debit.currency == credit.currency) {
            "Currency mismatch in journal line"
        }
    }
}

@Serializable
data class JournalEntry(
    val id: String,
    val voucherNumber: String,
    val voucherType: VoucherType,
    val sectorId: String,
    val bsDate: String,
    val adDate: String,
    val narration: String,
    val lines: List<JournalLine>,
    val isMemo: Boolean = false,
) {
    init {
        require(lines.isNotEmpty()) { "JournalEntry must have at least 1 line" }
        val currency = lines.first().debit.currency
        val totalDr = Money.sum(lines.map { it.debit }, currency)
        val totalCr = Money.sum(lines.map { it.credit }, currency)
        require(totalDr == totalCr) {
            "Double-entry invariant violated for $voucherNumber: sum(Dr)=${totalDr.paisa} != sum(Cr)=${totalCr.paisa}"
        }
    }

    fun totalDebit(): Money = Money.sum(lines.map { it.debit }, lines.first().debit.currency)
    fun totalCredit(): Money = Money.sum(lines.map { it.credit }, lines.first().credit.currency)
}

@Serializable
data class TrialBalanceRow(
    val account: Account,
    val debitTotal: Money,
    val creditTotal: Money,
    val netDebit: Money,
    val netCredit: Money,
)

@Serializable
data class TrialBalanceReport(
    val rows: List<TrialBalanceRow>,
    val totalDebits: Money,
    val totalCredits: Money,
    val totalNetDebits: Money,
    val totalNetCredits: Money,
) {
    val isBalanced: Boolean get() = totalDebits == totalCredits && totalNetDebits == totalNetCredits
}

@Serializable
data class ProfitAndLossReport(
    val totalIncome: Money,
    val totalExpense: Money,
    val netProfit: Money,
    val incomeLines: Map<String, Money>,
    val expenseLines: Map<String, Money>,
)

@Serializable
data class BalanceSheetReport(
    val totalAssets: Money,
    val totalLiabilities: Money,
    val totalEquityIncludingProfit: Money,
    val netProfitIncluded: Money,
    val assetLines: Map<String, Money>,
    val liabilityLines: Map<String, Money>,
    val equityLines: Map<String, Money>,
) {
    val isBalanced: Boolean get() = totalAssets == (totalLiabilities + totalEquityIncludingProfit)
}

@Serializable
data class CashFlowReport(
    val operatingCashFlow: Money,
    val investingCashFlow: Money,
    val financingCashFlow: Money,
    val netChangeInCash: Money,
    val openingCash: Money,
    val closingCash: Money,
)

@Serializable
data class BankReconciliationReport(
    val cashBookBalance: Money,
    val addChequesIssuedNotPresented: Money,
    val lessChequesDepositedNotCleared: Money,
    val addDirectCreditsNotInCashBook: Money,
    val lessBankChargesNotInCashBook: Money,
    val expectedPassBookBalance: Money,
    val actualPassBookBalance: Money,
    val unreconciledDifference: Money,
) {
    val isReconciled: Boolean get() = unreconciledDifference.isZero()
}

/**
 * Pure deterministic General Ledger & Financial Statement Engine.
 * Enforces sum(Dr) == sum(Cr) and Assets == Liabilities + Equity to 0 paisa drift.
 */
class GeneralLedger(
    val currency: String = "NPR",
) {
    private val accounts = linkedMapOf<String, Account>()
    private val entries = mutableListOf<JournalEntry>()

    fun registerAccount(account: Account) {
        accounts[account.id] = account
    }

    fun registerAccounts(list: Iterable<Account>) {
        list.forEach { registerAccount(it) }
    }

    fun getAccount(accountId: String): Account =
        accounts[accountId] ?: throw IllegalArgumentException("Unknown accountId: $accountId")

    fun allAccounts(): List<Account> = accounts.values.toList()

    fun allEntries(): List<JournalEntry> = entries.toList()

    fun post(entry: JournalEntry) {
        entry.lines.forEach { line ->
            require(accounts.containsKey(line.accountId)) {
                "Account not registered: ${line.accountId}"
            }
            require(line.debit.currency == currency) {
                "Ledger currency is $currency, got ${line.debit.currency}"
            }
        }
        entries.add(entry)
    }

    fun trialBalance(): TrialBalanceReport {
        val drMap = linkedMapOf<String, Long>()
        val crMap = linkedMapOf<String, Long>()
        for (entry in entries) {
            if (entry.isMemo) continue
            for (line in entry.lines) {
                drMap[line.accountId] = Money.safeAdd(drMap[line.accountId] ?: 0L, line.debit.paisa)
                crMap[line.accountId] = Money.safeAdd(crMap[line.accountId] ?: 0L, line.credit.paisa)
            }
        }
        val rows = mutableListOf<TrialBalanceRow>()
        var sumDr = 0L
        var sumCr = 0L
        var sumNetDr = 0L
        var sumNetCr = 0L
        for (acc in accounts.values) {
            val dr = drMap[acc.id] ?: 0L
            val cr = crMap[acc.id] ?: 0L
            if (dr == 0L && cr == 0L) continue
            val net = Money.safeSubtract(dr, cr)
            val netDr = if (net > 0L) net else 0L
            val netCr = if (net < 0L) -net else 0L
            rows += TrialBalanceRow(
                account = acc,
                debitTotal = Money(dr, currency),
                creditTotal = Money(cr, currency),
                netDebit = Money(netDr, currency),
                netCredit = Money(netCr, currency),
            )
            sumDr = Money.safeAdd(sumDr, dr)
            sumCr = Money.safeAdd(sumCr, cr)
            sumNetDr = Money.safeAdd(sumNetDr, netDr)
            sumNetCr = Money.safeAdd(sumNetCr, netCr)
        }
        return TrialBalanceReport(
            rows = rows,
            totalDebits = Money(sumDr, currency),
            totalCredits = Money(sumCr, currency),
            totalNetDebits = Money(sumNetDr, currency),
            totalNetCredits = Money(sumNetCr, currency),
        )
    }

    fun profitAndLoss(): ProfitAndLossReport {
        val tb = trialBalance()
        val incomeLines = linkedMapOf<String, Money>()
        val expenseLines = linkedMapOf<String, Money>()
        var totalIncome = 0L
        var totalExpense = 0L

        for (row in tb.rows) {
            when (row.account.type) {
                AccountType.INCOME -> {
                    val bal = Money.safeSubtract(row.creditTotal.paisa, row.debitTotal.paisa)
                    incomeLines[row.account.id] = Money(bal, currency)
                    totalIncome = Money.safeAdd(totalIncome, bal)
                }
                AccountType.EXPENSE -> {
                    val bal = Money.safeSubtract(row.debitTotal.paisa, row.creditTotal.paisa)
                    expenseLines[row.account.id] = Money(bal, currency)
                    totalExpense = Money.safeAdd(totalExpense, bal)
                }
                else -> {}
            }
        }
        val netProfit = Money.safeSubtract(totalIncome, totalExpense)
        return ProfitAndLossReport(
            totalIncome = Money(totalIncome, currency),
            totalExpense = Money(totalExpense, currency),
            netProfit = Money(netProfit, currency),
            incomeLines = incomeLines,
            expenseLines = expenseLines,
        )
    }

    fun balanceSheet(): BalanceSheetReport {
        val tb = trialBalance()
        val pnl = profitAndLoss()
        val assetLines = linkedMapOf<String, Money>()
        val liabilityLines = linkedMapOf<String, Money>()
        val equityLines = linkedMapOf<String, Money>()
        var totalAssets = 0L
        var totalLiabilities = 0L
        var totalEquity = 0L

        for (row in tb.rows) {
            when (row.account.type) {
                AccountType.ASSET -> {
                    val bal = Money.safeSubtract(row.debitTotal.paisa, row.creditTotal.paisa)
                    assetLines[row.account.id] = Money(bal, currency)
                    totalAssets = Money.safeAdd(totalAssets, bal)
                }
                AccountType.LIABILITY -> {
                    val bal = Money.safeSubtract(row.creditTotal.paisa, row.debitTotal.paisa)
                    liabilityLines[row.account.id] = Money(bal, currency)
                    totalLiabilities = Money.safeAdd(totalLiabilities, bal)
                }
                AccountType.EQUITY -> {
                    val bal = Money.safeSubtract(row.creditTotal.paisa, row.debitTotal.paisa)
                    equityLines[row.account.id] = Money(bal, currency)
                    totalEquity = Money.safeAdd(totalEquity, bal)
                }
                else -> {}
            }
        }
        val equityWithProfit = Money.safeAdd(totalEquity, pnl.netProfit.paisa)
        return BalanceSheetReport(
            totalAssets = Money(totalAssets, currency),
            totalLiabilities = Money(totalLiabilities, currency),
            totalEquityIncludingProfit = Money(equityWithProfit, currency),
            netProfitIncluded = pnl.netProfit,
            assetLines = assetLines,
            liabilityLines = liabilityLines,
            equityLines = equityLines,
        )
    }

    fun cashFlowIndirect(openingCash: Money = Money.ZERO_NPR): CashFlowReport {
        val pnl = profitAndLoss()
        val tb = trialBalance()
        var operating = pnl.netProfit.paisa
        var investing = 0L
        var financing = 0L
        var closingCash = 0L

        for (row in tb.rows) {
            val acc = row.account
            when (acc.type) {
                AccountType.ASSET -> {
                    val bal = Money.safeSubtract(row.debitTotal.paisa, row.creditTotal.paisa)
                    if (acc.isCashOrBank) {
                        closingCash = Money.safeAdd(closingCash, bal)
                    } else if (acc.isCurrent) {
                        // Increase in non-cash current asset is cash outflow
                        operating = Money.safeSubtract(operating, bal)
                    } else {
                        // Increase in non-current asset is investing outflow
                        investing = Money.safeSubtract(investing, bal)
                    }
                }
                AccountType.LIABILITY -> {
                    val bal = Money.safeSubtract(row.creditTotal.paisa, row.debitTotal.paisa)
                    if (acc.isCurrent) {
                        operating = Money.safeAdd(operating, bal)
                    } else {
                        financing = Money.safeAdd(financing, bal)
                    }
                }
                AccountType.EQUITY -> {
                    val bal = Money.safeSubtract(row.creditTotal.paisa, row.debitTotal.paisa)
                    financing = Money.safeAdd(financing, bal)
                }
                else -> {}
            }
        }
        val netChange = Money.safeAdd(Money.safeAdd(operating, investing), financing)
        return CashFlowReport(
            operatingCashFlow = Money(operating, currency),
            investingCashFlow = Money(investing, currency),
            financingCashFlow = Money(financing, currency),
            netChangeInCash = Money(netChange, currency),
            openingCash = openingCash,
            closingCash = Money(closingCash, currency),
        )
    }

    companion object {
        fun reconcileBank(
            cashBookBalance: Money,
            chequesIssuedNotPresented: Money,
            chequesDepositedNotCleared: Money,
            directCreditsNotInCashBook: Money,
            bankChargesNotInCashBook: Money,
            actualPassBookBalance: Money,
        ): BankReconciliationReport {
            val expected = cashBookBalance +
                chequesIssuedNotPresented -
                chequesDepositedNotCleared +
                directCreditsNotInCashBook -
                bankChargesNotInCashBook
            val diff = actualPassBookBalance - expected
            return BankReconciliationReport(
                cashBookBalance = cashBookBalance,
                addChequesIssuedNotPresented = chequesIssuedNotPresented,
                lessChequesDepositedNotCleared = chequesDepositedNotCleared,
                addDirectCreditsNotInCashBook = directCreditsNotInCashBook,
                lessBankChargesNotInCashBook = bankChargesNotInCashBook,
                expectedPassBookBalance = expected,
                actualPassBookBalance = actualPassBookBalance,
                unreconciledDifference = diff,
            )
        }
    }
}
