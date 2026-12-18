package np.com.sudip.sector.logistics

import kotlinx.serialization.Serializable
import np.com.sudip.core.math.CustomsLandedCostResult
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
data class ConsignmentNoteBillty(
    val billtyNo: String,
    val clientId: String,
    val vehicleNo: String,
    val bsDate: String,
    val adDate: String,
    val freightCharge: Money,
    val distanceKm: FixedDecimal,
    val fuelLitersConsumed: FixedDecimal,
    val expectedKmPerLiter: FixedDecimal,
) {
    fun actualKmPerLiter(): FixedDecimal =
        if (fuelLitersConsumed.isZero()) FixedDecimal.ZERO else distanceKm.divide(fuelLitersConsumed, 2, RoundingMode.HALF_UP)

    fun isFuelAnomaly(): Boolean =
        actualKmPerLiter() < (expectedKmPerLiter * FixedDecimal.parse("0.80"))
}

class LogisticsModule : SectorModuleProvider {
    override val manifest = ExtensionManifest(
        id = "np.com.sudip.sector.logistics",
        name = "Logistics, Freight & Border Customs",
        version = "1.0.0",
        author = "SUDIP Contributors",
        requiredPermissions = setOf(ExtensionPermission.PROVIDE_SECTOR_MODULE),
    )

    override val sectorId: String = "logistics"
    override val sectorNameEn: String = "Logistics, Freight & Customs"
    override val sectorNameNe: String = "ढुवानी, फ्रेट र भन्सार"

    fun postConsignmentBillty(billty: ConsignmentNoteBillty): JournalEntry = JournalEntry(
        id = "GL-${billty.billtyNo}",
        voucherNumber = billty.billtyNo,
        voucherType = VoucherType.SALES,
        sectorId = sectorId,
        bsDate = billty.bsDate,
        adDate = billty.adDate,
        narration = "Consignment ${billty.billtyNo} Vehicle ${billty.vehicleNo}",
        lines = listOf(
            JournalLine("1100", debit = billty.freightCharge, partyId = billty.clientId, narration = "Freight AR ${billty.billtyNo}"),
            JournalLine("4010", credit = billty.freightCharge, narration = "Freight revenue ${billty.billtyNo}"),
        ),
    )

    fun postCustomsImport(
        declarationNo: String,
        supplierId: String,
        bsDate: String,
        adDate: String,
        cifValue: Money,
        customsRatePct: FixedDecimal,
        exciseRatePct: FixedDecimal,
        freightAndInsurance: Money,
        quantityUnits: Long,
    ): Pair<CustomsLandedCostResult, JournalEntry> {
        val landed = TaxAndSectorMathEngine.calculateCustomsLandedCost(
            cifValue = cifValue,
            customsRatePercent = customsRatePct,
            exciseRatePercent = exciseRatePct,
            freightAndInsurance = freightAndInsurance,
            quantityUnits = quantityUnits,
            vatRate = VatRate.STANDARD_13,
        )
        val dutyAndClearing = landed.customsDuty + landed.exciseDuty + landed.freightAndInsurance + landed.vat13Pct
        val entry = JournalEntry(
            id = "GL-$declarationNo",
            voucherNumber = declarationNo,
            voucherType = VoucherType.PURCHASE,
            sectorId = sectorId,
            bsDate = bsDate,
            adDate = adDate,
            narration = "Customs Import $declarationNo ($quantityUnits units)",
            lines = listOf(
                JournalLine("1200", debit = landed.totalLandedCostExclVat, narration = "Landed inventory $declarationNo"),
                JournalLine("1250", debit = landed.vat13Pct, narration = "Import VAT ITC $declarationNo"),
                JournalLine("2001", credit = cifValue, partyId = supplierId, narration = "Foreign supplier CIF"),
                JournalLine("1002", credit = dutyAndClearing, narration = "Customs duty, excise, clearing & VAT paid"),
            ),
        )
        return landed to entry
    }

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
