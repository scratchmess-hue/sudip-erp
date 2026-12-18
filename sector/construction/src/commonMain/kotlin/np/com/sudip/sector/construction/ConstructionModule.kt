package np.com.sudip.sector.construction

import kotlinx.serialization.Serializable
import np.com.sudip.core.math.EvmMetrics
import np.com.sudip.core.math.FixedDecimal
import np.com.sudip.core.math.JournalEntry
import np.com.sudip.core.math.JournalLine
import np.com.sudip.core.math.Money
import np.com.sudip.core.math.RoundingMode
import np.com.sudip.core.math.TaxAndSectorMathEngine
import np.com.sudip.core.math.VatRate
import np.com.sudip.core.math.VoucherType
import np.com.sudip.plugin.api.EconomicEvent
import np.com.sudip.plugin.api.ExtensionManifest
import np.com.sudip.plugin.api.ExtensionPermission
import np.com.sudip.plugin.api.SectorModuleProvider

@Serializable
data class MeasurementBookEntry(
    val itemCode: String,
    val description: String,
    val count: FixedDecimal,
    val lengthM: FixedDecimal,
    val breadthM: FixedDecimal,
    val heightM: FixedDecimal,
    val deductionQty: FixedDecimal = FixedDecimal.ZERO,
    val boqUnitRate: Money,
) {
    fun netQuantity(): FixedDecimal =
        (count * lengthM * breadthM * heightM - deductionQty).rescale(3, RoundingMode.HALF_UP)

    fun grossAmount(): Money {
        val qty = netQuantity()
        val amtPaisa = (FixedDecimal.fromScaled(boqUnitRate.paisa, 0) * qty).roundToLong(0, RoundingMode.HALF_UP)
        return Money(amtPaisa, boqUnitRate.currency)
    }
}

@Serializable
data class InterimPaymentCertificate(
    val ipcNo: String,
    val projectId: String,
    val clientId: String,
    val bsDate: String,
    val adDate: String,
    val grossWorkDone: Money,
    val mobilizationAdvanceRecovery: Money,
    val retentionMoney5Pct: Money,
    val vat13Pct: Money,
    val tdsDeduction1_5Pct: Money,
    val netReceivable: Money,
)

class ConstructionModule : SectorModuleProvider {
    override val manifest = ExtensionManifest(
        id = "np.com.sudip.sector.construction",
        name = "Civil Construction & Project BOQ",
        version = "1.0.0",
        author = "SUDIP Contributors",
        requiredPermissions = setOf(ExtensionPermission.PROVIDE_SECTOR_MODULE),
    )

    override val sectorId: String = "construction"
    override val sectorNameEn: String = "Civil Construction & BOQ"
    override val sectorNameNe: String = "निर्माण तथा बीओक्यू"

    fun generateIpc(
        ipcNo: String,
        projectId: String,
        clientId: String,
        bsDate: String,
        adDate: String,
        measurements: List<MeasurementBookEntry>,
        mobilizationRecovery: Money = Money.ZERO_NPR,
    ): Pair<InterimPaymentCertificate, JournalEntry> {
        val grossWork = Money.sum(measurements.map { it.grossAmount() }, "NPR")
        val vat = TaxAndSectorMathEngine.calculateVat(grossWork, VatRate.STANDARD_13, isDigitalPayment = false).netVatPayable
        val retention = grossWork.percent(FixedDecimal.fromLong(5), RoundingMode.HALF_UP)
        val tds = grossWork.percent(FixedDecimal.parse("1.5"), RoundingMode.HALF_UP)
        val netReceivable = grossWork + vat - mobilizationRecovery - retention - tds

        val ipc = InterimPaymentCertificate(
            ipcNo = ipcNo,
            projectId = projectId,
            clientId = clientId,
            bsDate = bsDate,
            adDate = adDate,
            grossWorkDone = grossWork,
            mobilizationAdvanceRecovery = mobilizationRecovery,
            retentionMoney5Pct = retention,
            vat13Pct = vat,
            tdsDeduction1_5Pct = tds,
            netReceivable = netReceivable,
        )

        val lines = mutableListOf(
            JournalLine("1100", debit = netReceivable, costCentreId = projectId, partyId = clientId, narration = "IPC Net Receivable $ipcNo"),
            JournalLine("1100", debit = retention, costCentreId = projectId, partyId = clientId, narration = "Retention Money Receivable 5%"),
            JournalLine("1250", debit = tds, costCentreId = projectId, narration = "Advance TDS deducted by client 1.5%"),
            JournalLine("4010", credit = grossWork, costCentreId = projectId, narration = "IPC Contract Revenue $ipcNo"),
            JournalLine("2100", credit = vat, costCentreId = projectId, narration = "IPC Output VAT 13%"),
        )
        if (mobilizationRecovery.isPositive()) {
            lines.add(3, JournalLine("2001", debit = mobilizationRecovery, costCentreId = projectId, narration = "Mobilization advance recovery"))
        }

        val entry = JournalEntry(
            id = "GL-$ipcNo",
            voucherNumber = ipcNo,
            voucherType = VoucherType.SALES,
            sectorId = sectorId,
            bsDate = bsDate,
            adDate = adDate,
            narration = "IPC $ipcNo for project $projectId",
            lines = lines,
        )
        return ipc to entry
    }

    fun computeEvm(pv: Money, ev: Money, ac: Money, bac: Money): EvmMetrics =
        TaxAndSectorMathEngine.calculateEvm(pv, ev, ac, bac)

    override fun toJournalEntry(event: EconomicEvent): JournalEntry = JournalEntry(
        id = "GL-${event.eventId}",
        voucherNumber = event.eventId,
        voucherType = VoucherType.SALES,
        sectorId = sectorId,
        bsDate = event.bsDate,
        adDate = event.adDate,
        narration = event.description,
        lines = listOf(
            JournalLine("1100", debit = event.amount, narration = event.description),
            JournalLine("4010", credit = event.amount, narration = event.description),
        ),
    )
}
