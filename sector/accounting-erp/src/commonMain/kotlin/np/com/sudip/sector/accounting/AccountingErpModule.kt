package np.com.sudip.sector.accounting

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import np.com.sudip.core.math.Account
import np.com.sudip.core.math.AccountType
import np.com.sudip.core.math.FixedDecimal
import np.com.sudip.core.math.JournalEntry
import np.com.sudip.core.math.JournalLine
import np.com.sudip.core.math.Money
import np.com.sudip.core.math.NepalPayrollInput
import np.com.sudip.core.math.NepalPayrollTaxResult
import np.com.sudip.core.math.RoundingMode
import np.com.sudip.core.math.TaxAndSectorMathEngine
import np.com.sudip.core.math.VatRate
import np.com.sudip.core.math.VoucherType
import np.com.sudip.plugin.api.EconomicEvent
import np.com.sudip.plugin.api.ExtensionManifest
import np.com.sudip.plugin.api.ExtensionPermission
import np.com.sudip.plugin.api.SectorModuleProvider

@Serializable
enum class PaymentMode { CASH, BANK_TRANSFER, QR_DIGITAL, CARD, WALLET, MOBILE_BANKING, CREDIT }

@Serializable
data class TaxInvoiceLine(
    val itemCode: String,
    val description: String,
    val quantity: Long,
    val unitPrice: Money,
    val vatRate: VatRate,
) {
    val lineSubtotal: Money get() = unitPrice * quantity
}

@Serializable
data class TaxInvoice(
    val invoiceNo: String,
    val partyId: String,
    val partyPan: String?,
    val bsDate: String,
    val adDate: String,
    val paymentMode: PaymentMode,
    val lines: List<TaxInvoiceLine>,
    val currency: String = "NPR",
    val nrbExchangeRateToNpr: FixedDecimal = FixedDecimal.ONE,
    val isImmutablePosted: Boolean = true,
) {
    val isDigitalPayment: Boolean
        get() = paymentMode in setOf(
            PaymentMode.QR_DIGITAL,
            PaymentMode.CARD,
            PaymentMode.WALLET,
            PaymentMode.MOBILE_BANKING,
        )
}

@Serializable
data class IrdCbmsPayload(
    val sellerPan: String,
    val buyerPan: String,
    val invoiceNo: String,
    val invoiceDateBs: String,
    val totalSalesNpr: String,
    val taxableSalesVatNpr: String,
    val vatAmountNpr: String,
    val digitalVatDiscountNpr: String,
    val isRealTime: Boolean = true,
)

@Serializable
data class ForexSettlementResult(
    val invoiceNo: String,
    val foreignAmount: Money,
    val bookingRate: FixedDecimal,
    val settlementRate: FixedDecimal,
    val bookedNpr: Money,
    val settledNpr: Money,
    val realizedGainOrLossNpr: Money,
)

@Serializable
data class AgingBuckets(
    val current0To30: Money,
    val days31To60: Money,
    val days61To90: Money,
    val over90Days: Money,
) {
    val total: Money get() = current0To30 + days31To60 + days61To90 + over90Days
}

@Serializable
data class StockBatch(
    val batchId: String,
    val itemCode: String,
    val godown: String,
    val qtyAvailable: Long,
    val unitCost: Money,
    val mfgBsDate: String,
    val expBsDate: String,
)

@Serializable
enum class ValuationMethod { FIFO, WEIGHTED_AVERAGE, FEFO }

@Serializable
enum class CbmsThresholdTier(val thresholdNpr: Money, val label: String) {
    HOSPITALITY_ISP_5CR(Money.npr(50_000_000), "NPR 5 Cr (Hospitality / ISP)"),
    MART_BUDGET_10CR(Money.npr(100_000_000), "NPR 10 Cr (Departmental Marts / FY 2083/84)"),
    GENERAL_IRD_20CR(Money.npr(200_000_000), "NPR 20 Cr (General IRD CBMS Mandate)"),
}

object StandardNepalChartOfAccounts {
    val ALL: List<Account> = listOf(
        Account("1001", "1001", "Cash in Hand", "नगद मौज्दात", AccountType.ASSET, isCashOrBank = true, isCurrent = true),
        Account("1002", "1002", "Bank Account", "बैंक खाता", AccountType.ASSET, isCashOrBank = true, isCurrent = true),
        Account("1100", "1100", "Accounts Receivable", "आसामी खाता", AccountType.ASSET, isCurrent = true),
        Account("1200", "1200", "Inventory Stock", "स्टक मौज्दात", AccountType.ASSET, isCurrent = true),
        Account("1250", "1250", "VAT Receivable (ITC)", "भ्याट क्रेडिट", AccountType.ASSET, isCurrent = true),
        Account("1500", "1500", "Property Plant & Equipment", "स्थिर सम्पत्ति", AccountType.ASSET, isCurrent = false),
        Account("2001", "2001", "Accounts Payable", "तिर्नुपर्ने खाता", AccountType.LIABILITY, isCurrent = true),
        Account("2100", "2100", "VAT Payable", "तिर्नुपर्ने भ्याट", AccountType.LIABILITY, isCurrent = true),
        Account("2110", "2110", "TDS Payable", "तिर्नुपर्ने टीडीएस", AccountType.LIABILITY, isCurrent = true),
        Account("2120", "2120", "SSF 31% Payable", "सामाजिक सुरक्षा कोष", AccountType.LIABILITY, isCurrent = true),
        Account("2130", "2130", "Salary Payable", "तिर्नुपर्ने तलब", AccountType.LIABILITY, isCurrent = true),
        Account("2200", "2200", "Member Savings & Deposits", "सदस्य बचत", AccountType.LIABILITY, isCurrent = true),
        Account("2500", "2500", "Term Loan Payable", "दीर्घकालीन ऋण", AccountType.LIABILITY, isCurrent = false),
        Account("3001", "3001", "Share Capital / Owner Equity", "शेयर पूँजी", AccountType.EQUITY, isCurrent = false),
        Account("3100", "3100", "Retained Earnings & Reserves", "जगेडा कोष", AccountType.EQUITY, isCurrent = false),
        Account("4001", "4001", "Sales & Operating Revenue", "बिक्री आम्दानी", AccountType.INCOME, isCurrent = true),
        Account("4010", "4010", "Service & Fee Income", "सेवा आम्दानी", AccountType.INCOME, isCurrent = true),
        Account("4020", "4020", "Forex Realized Gain", "विदेशी मुद्रा नाफा", AccountType.INCOME, isCurrent = true),
        Account("5001", "5001", "Cost of Goods Sold", "बिक्री लागत", AccountType.EXPENSE, isCurrent = true),
        Account("5100", "5100", "Salary & Staff Expense", "तलब तथा भत्ता", AccountType.EXPENSE, isCurrent = true),
        Account("5110", "5110", "SSF Employer 20% Contribution", "रोजगारदाता SSF २०%", AccountType.EXPENSE, isCurrent = true),
        Account("5200", "5200", "Operating & Admin Expense", "सञ्चालन खर्च", AccountType.EXPENSE, isCurrent = true),
        Account("5210", "5210", "Forex Realized Loss", "विदेशी मुद्रा घाटा", AccountType.EXPENSE, isCurrent = true),
        Account("5300", "5300", "Depreciation & Provisions", "ह्रासकट्टी तथा व्यवस्था", AccountType.EXPENSE, isCurrent = true),
    )
}

class AccountingErpModule : SectorModuleProvider {
    override val manifest = ExtensionManifest(
        id = "np.com.sudip.sector.accounting",
        name = "Accounting, ERP, Inventory, Tax, Banking & Payroll",
        version = "1.0.0",
        author = "SUDIP Contributors",
        requiredPermissions = setOf(
            ExtensionPermission.PROVIDE_SECTOR_MODULE,
            ExtensionPermission.PROVIDE_TAX_RULES,
        ),
    )

    override val sectorId: String = "accounting-erp"
    override val sectorNameEn: String = "Accounting, ERP, Tax & Payroll"
    override val sectorNameNe: String = "लेखा, इआरपी, कर र तलब"

    private val json = Json { prettyPrint = false }

    fun postTaxInvoice(invoice: TaxInvoice, sellerPan: String = "300000001"): Pair<JournalEntry, IrdCbmsPayload> {
        var totalTaxableNpr = 0L
        var totalNetVatNpr = 0L
        var totalDiscountNpr = 0L

        for (line in invoice.lines) {
            val subForeign = line.lineSubtotal
            val subNprPaisa = if (invoice.currency == "NPR") {
                subForeign.paisa
            } else {
                subForeign.timesDecimal(invoice.nrbExchangeRateToNpr, RoundingMode.HALF_UP).paisa
            }
            val vatRes = TaxAndSectorMathEngine.calculateVat(
                taxableAmount = Money(subNprPaisa, "NPR"),
                rate = line.vatRate,
                isDigitalPayment = invoice.isDigitalPayment,
            )
            totalTaxableNpr = Money.safeAdd(totalTaxableNpr, vatRes.taxableAmount.paisa)
            totalNetVatNpr = Money.safeAdd(totalNetVatNpr, vatRes.netVatPayable.paisa)
            totalDiscountNpr = Money.safeAdd(totalDiscountNpr, vatRes.digitalPaymentDiscount.paisa)
        }

        val taxableMoney = Money(totalTaxableNpr, "NPR")
        val vatMoney = Money(totalNetVatNpr, "NPR")
        val grandTotal = taxableMoney + vatMoney

        val debitAccount = when (invoice.paymentMode) {
            PaymentMode.CASH -> "1001"
            PaymentMode.CREDIT -> "1100"
            else -> "1002"
        }

        val lines = mutableListOf(
            JournalLine(debitAccount, debit = grandTotal, partyId = invoice.partyId, narration = "Invoice ${invoice.invoiceNo}"),
            JournalLine("4001", credit = taxableMoney, narration = "Taxable sales ${invoice.invoiceNo}"),
        )
        if (vatMoney.isPositive()) {
            lines += JournalLine("2100", credit = vatMoney, narration = "Output VAT ${invoice.invoiceNo}")
        }

        val entry = JournalEntry(
            id = "GL-${invoice.invoiceNo}",
            voucherNumber = invoice.invoiceNo,
            voucherType = VoucherType.SALES,
            sectorId = sectorId,
            bsDate = invoice.bsDate,
            adDate = invoice.adDate,
            narration = "Tax Invoice ${invoice.invoiceNo} (${invoice.paymentMode})",
            lines = lines,
        )

        val cbms = IrdCbmsPayload(
            sellerPan = sellerPan,
            buyerPan = invoice.partyPan ?: "",
            invoiceNo = invoice.invoiceNo,
            invoiceDateBs = invoice.bsDate,
            totalSalesNpr = grandTotal.toMajorString(),
            taxableSalesVatNpr = taxableMoney.toMajorString(),
            vatAmountNpr = vatMoney.toMajorString(),
            digitalVatDiscountNpr = Money(totalDiscountNpr, "NPR").toMajorString(),
        )
        return entry to cbms
    }

    fun postCreditNote(
        creditNoteNo: String,
        originalInvoiceNo: String,
        partyId: String,
        bsDate: String,
        adDate: String,
        taxableReturnNpr: Money,
        vatReturnNpr: Money,
    ): JournalEntry {
        val total = taxableReturnNpr + vatReturnNpr
        val lines = mutableListOf(
            JournalLine("4001", debit = taxableReturnNpr, narration = "Sales return for $originalInvoiceNo"),
            JournalLine("1100", credit = total, partyId = partyId, narration = "Credit Note $creditNoteNo"),
        )
        if (vatReturnNpr.isPositive()) {
            lines.add(1, JournalLine("2100", debit = vatReturnNpr, narration = "VAT adjustment $creditNoteNo"))
        }
        return JournalEntry(
            id = "GL-$creditNoteNo",
            voucherNumber = creditNoteNo,
            voucherType = VoucherType.CREDIT_NOTE,
            sectorId = sectorId,
            bsDate = bsDate,
            adDate = adDate,
            narration = "Credit Note $creditNoteNo against $originalInvoiceNo",
            lines = lines,
        )
    }

    fun settleForeignCurrencyInvoice(
        invoiceNo: String,
        partyId: String,
        foreignAmount: Money,
        bookingRate: FixedDecimal,
        settlementRate: FixedDecimal,
        bsDate: String,
        adDate: String,
    ): Pair<ForexSettlementResult, JournalEntry> {
        val bookedNpr = Money(foreignAmount.timesDecimal(bookingRate, RoundingMode.HALF_UP).paisa, "NPR")
        val settledNpr = Money(foreignAmount.timesDecimal(settlementRate, RoundingMode.HALF_UP).paisa, "NPR")
        val diff = settledNpr - bookedNpr

        val lines = mutableListOf(
            JournalLine("1002", debit = settledNpr, narration = "Forex receipt $invoiceNo @ $settlementRate"),
            JournalLine("1100", credit = bookedNpr, partyId = partyId, narration = "AR settlement $invoiceNo"),
        )
        if (diff.isPositive()) {
            lines += JournalLine("4020", credit = diff, narration = "Realized Forex Gain $invoiceNo")
        } else if (diff.isNegative()) {
            lines += JournalLine("5210", debit = diff.abs(), narration = "Realized Forex Loss $invoiceNo")
        }

        val entry = JournalEntry(
            id = "GL-FX-$invoiceNo",
            voucherNumber = "FX-$invoiceNo",
            voucherType = VoucherType.RECEIPT,
            sectorId = sectorId,
            bsDate = bsDate,
            adDate = adDate,
            narration = "Forex settlement $invoiceNo",
            lines = lines,
        )
        val res = ForexSettlementResult(invoiceNo, foreignAmount, bookingRate, settlementRate, bookedNpr, settledNpr, diff)
        return res to entry
    }

    fun postMonthlyPayroll(
        voucherNo: String,
        employeeId: String,
        bsDate: String,
        adDate: String,
        input: NepalPayrollInput,
    ): Pair<NepalPayrollTaxResult, JournalEntry> {
        val annual = TaxAndSectorMathEngine.calculateNepalPayrollTax(input)
        val grossMo = input.monthlyBasicSalary + input.monthlyAllowances
        val ssfEmpMo = annual.ssfEmployee11Pct.divRound(input.monthsWorked.toLong(), RoundingMode.HALF_UP)
        val ssfErMo = annual.ssfEmployer20Pct.divRound(input.monthsWorked.toLong(), RoundingMode.HALF_UP)
        val tdsMo = annual.monthlyTds
        val netPayableMo = grossMo - ssfEmpMo - tdsMo

        val lines = mutableListOf(
            JournalLine("5100", debit = grossMo, partyId = employeeId, narration = "Monthly salary"),
            JournalLine("2130", credit = netPayableMo, partyId = employeeId, narration = "Net salary payable"),
        )
        if (ssfErMo.isPositive()) {
            lines += JournalLine("5110", debit = ssfErMo, partyId = employeeId, narration = "Employer SSF 20%")
        }
        val totalSsfMo = ssfEmpMo + ssfErMo
        if (totalSsfMo.isPositive()) {
            lines += JournalLine("2120", credit = totalSsfMo, narration = "SSF 31% payable")
        }
        if (tdsMo.isPositive()) {
            lines += JournalLine("2110", credit = tdsMo, narration = "Salary TDS payable")
        }

        val entry = JournalEntry(
            id = "GL-$voucherNo",
            voucherNumber = voucherNo,
            voucherType = VoucherType.JOURNAL,
            sectorId = sectorId,
            bsDate = bsDate,
            adDate = adDate,
            narration = "Payroll posting $voucherNo for $employeeId",
            lines = lines,
        )
        return annual to entry
    }

    fun issueStock(
        batches: List<StockBatch>,
        qtyToIssue: Long,
        method: ValuationMethod,
    ): Pair<Money, List<StockBatch>> {
        require(qtyToIssue > 0L) { "Issue qty must be > 0" }
        val totalAvail = batches.sumOf { it.qtyAvailable }
        require(totalAvail >= qtyToIssue) { "Insufficient stock: available=$totalAvail requested=$qtyToIssue" }

        if (method == ValuationMethod.WEIGHTED_AVERAGE) {
            var totalValPaisa = 0L
            for (b in batches) {
                totalValPaisa = Money.safeAdd(totalValPaisa, (b.unitCost * b.qtyAvailable).paisa)
            }
            val avgUnitCostPaisa = FixedDecimal.fromScaled(totalValPaisa, 0)
                .divide(FixedDecimal.fromLong(totalAvail), 0, RoundingMode.HALF_UP)
                .roundToLong(0, RoundingMode.HALF_UP)
            val cogs = Money(Money.safeMultiply(avgUnitCostPaisa, qtyToIssue), batches.first().unitCost.currency)
            var rem = qtyToIssue
            val updated = batches.map { b ->
                if (rem == 0L) b else {
                    val take = minOf(rem, b.qtyAvailable)
                    rem -= take
                    b.copy(qtyAvailable = b.qtyAvailable - take)
                }
            }
            return cogs to updated
        }

        val ordered = when (method) {
            ValuationMethod.FIFO -> batches.sortedBy { it.mfgBsDate }
            ValuationMethod.FEFO -> batches.sortedBy { it.expBsDate }
            ValuationMethod.WEIGHTED_AVERAGE -> batches
        }
        var rem = qtyToIssue
        var cogsPaisa = 0L
        val updated = ordered.map { b ->
            if (rem == 0L || b.qtyAvailable == 0L) b else {
                val take = minOf(rem, b.qtyAvailable)
                rem -= take
                cogsPaisa = Money.safeAdd(cogsPaisa, (b.unitCost * take).paisa)
                b.copy(qtyAvailable = b.qtyAvailable - take)
            }
        }
        return Money(cogsPaisa, batches.first().unitCost.currency) to updated
    }

    fun checkCbmsThreshold(annualTurnoverNpr: Money, tier: CbmsThresholdTier): Boolean =
        annualTurnoverNpr >= tier.thresholdNpr

    override fun toJournalEntry(event: EconomicEvent): JournalEntry {
        val dr = event.metadata["debitAccountId"] ?: "1001"
        val cr = event.metadata["creditAccountId"] ?: "4001"
        return JournalEntry(
            id = "GL-${event.eventId}",
            voucherNumber = event.eventId,
            voucherType = VoucherType.JOURNAL,
            sectorId = sectorId,
            bsDate = event.bsDate,
            adDate = event.adDate,
            narration = event.description,
            lines = listOf(
                JournalLine(dr, debit = event.amount, narration = event.description),
                JournalLine(cr, credit = event.amount, narration = event.description),
            ),
        )
    }

    fun serializeCbmsJson(payload: IrdCbmsPayload): String = json.encodeToString(payload)
}
