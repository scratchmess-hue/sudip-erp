package np.com.sudip.sector.cooperative

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import np.com.sudip.core.math.DepreciationAndFinancingEngine
import np.com.sudip.core.math.EmiScheduleResult
import np.com.sudip.core.math.FixedDecimal
import np.com.sudip.core.math.JournalEntry
import np.com.sudip.core.math.JournalLine
import np.com.sudip.core.math.Money
import np.com.sudip.core.math.PearlsRatios
import np.com.sudip.core.math.TaxAndSectorMathEngine
import np.com.sudip.core.math.VoucherType
import np.com.sudip.plugin.api.EconomicEvent
import np.com.sudip.plugin.api.ExtensionManifest
import np.com.sudip.plugin.api.ExtensionPermission
import np.com.sudip.plugin.api.SectorModuleProvider

@Serializable
enum class CooperativeJurisdictionTier(val maxSingleMemberDepositNpr: Money) {
    LOCAL_1M(Money.npr(1_000_000)),
    PROVINCIAL_2_5M(Money.npr(2_500_000)),
    FEDERAL_5M(Money.npr(5_000_000)),
}

@Serializable
data class CopomisJsonApiReport(
    val contentType: String = "application/vnd.api+json",
    val cooperativeRegNo: String,
    val bsMonth: String,
    val totalSavingsNpr: String,
    val totalLoansNpr: String,
    val npaProvisionNpr: String,
    val cibReportableLoansCount: Int,
)

class CooperativeModule : SectorModuleProvider {
    override val manifest = ExtensionManifest(
        id = "np.com.sudip.sector.cooperative",
        name = "Microfinance & Savings Cooperative",
        version = "1.0.0",
        author = "SUDIP Contributors",
        requiredPermissions = setOf(ExtensionPermission.PROVIDE_SECTOR_MODULE),
    )

    override val sectorId: String = "cooperative"
    override val sectorNameEn: String = "Microfinance & Cooperative"
    override val sectorNameNe: String = "लघुवित्त तथा बचत सहकारी"

    private val json = Json { prettyPrint = false }

    /**
     * NCRA/2081 Prudential Compliance checks:
     * - Deposit caps: 1M / 2.5M / 5M NPR
     * - Dividend cap: max 15%
     * - CIB reporting flag for loans > NPR 1,000,000
     */
    fun checkDepositCapCompliant(memberTotalDeposit: Money, tier: CooperativeJurisdictionTier): Boolean =
        memberTotalDeposit <= tier.maxSingleMemberDepositNpr

    fun checkDividendCapCompliant(proposedDividendRatePct: FixedDecimal): Boolean =
        proposedDividendRatePct <= FixedDecimal.fromLong(15)

    fun requiresCibReporting(loanAmount: Money): Boolean =
        loanAmount > Money.npr(1_000_000)

    fun buildLoanSchedule(principal: Money, annualRatePct: FixedDecimal, tenureMonths: Int): EmiScheduleResult =
        DepreciationAndFinancingEngine.reducingBalanceEmiSchedule(principal, annualRatePct, tenureMonths)

    fun postMemberSavingsCollection(
        receiptNo: String,
        memberId: String,
        bsDate: String,
        adDate: String,
        depositAmount: Money,
    ): JournalEntry = JournalEntry(
        id = "GL-$receiptNo",
        voucherNumber = receiptNo,
        voucherType = VoucherType.RECEIPT,
        sectorId = sectorId,
        bsDate = bsDate,
        adDate = adDate,
        narration = "Cooperative member savings collection $receiptNo",
        lines = listOf(
            JournalLine("1001", debit = depositAmount, narration = "Field collector cash $receiptNo"),
            JournalLine("2200", credit = depositAmount, partyId = memberId, narration = "Member savings deposit $memberId"),
        ),
    )

    fun exportCopomisJsonApi(
        cooperativeRegNo: String,
        bsMonth: String,
        totalSavings: Money,
        totalLoans: Money,
        delinquent1To12m: Money,
        delinquentOver12m: Money,
        loanAmounts: List<Money>,
    ): String {
        val npa = TaxAndSectorMathEngine.calculateCooperativeNpaProvision(delinquent1To12m, delinquentOver12m)
        val cibCount = loanAmounts.count { requiresCibReporting(it) }
        val payload = CopomisJsonApiReport(
            cooperativeRegNo = cooperativeRegNo,
            bsMonth = bsMonth,
            totalSavingsNpr = totalSavings.toMajorString(),
            totalLoansNpr = totalLoans.toMajorString(),
            npaProvisionNpr = npa.toMajorString(),
            cibReportableLoansCount = cibCount,
        )
        return json.encodeToString(payload)
    }

    fun computePearls(
        allowanceForLoanLoss: Money,
        delinquentGt12m: Money,
        delinquent1To12m: Money,
        netLoans: Money,
        totalAssets: Money,
        prevTotalAssets: Money,
        savingsDeposits: Money,
        externalCredit: Money,
        institutionalCapital: Money,
        nonEarningAssets: Money,
        netLoanIncome: Money,
        avgLoanPortfolio: Money,
        financialCostOfDeposits: Money,
        avgSavingsDeposits: Money,
        operatingExpenses: Money,
        avgTotalAssets: Money,
        netIncome: Money,
        liquidAssets: Money,
        shortTermPayables: Money,
        liquidityReserves: Money,
    ): PearlsRatios = TaxAndSectorMathEngine.calculatePearlsRatios(
        allowanceForLoanLoss, delinquentGt12m, delinquent1To12m, netLoans, totalAssets, prevTotalAssets,
        savingsDeposits, externalCredit, institutionalCapital, nonEarningAssets, netLoanIncome, avgLoanPortfolio,
        financialCostOfDeposits, avgSavingsDeposits, operatingExpenses, avgTotalAssets, netIncome,
        liquidAssets, shortTermPayables, liquidityReserves,
    )

    override fun toJournalEntry(event: EconomicEvent): JournalEntry = JournalEntry(
        id = "GL-${event.eventId}",
        voucherNumber = event.eventId,
        voucherType = VoucherType.RECEIPT,
        sectorId = sectorId,
        bsDate = event.bsDate,
        adDate = event.adDate,
        narration = event.description,
        lines = listOf(
            JournalLine("1001", debit = event.amount, narration = event.description),
            JournalLine("2200", credit = event.amount, narration = event.description),
        ),
    )
}
