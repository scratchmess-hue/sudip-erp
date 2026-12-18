package np.com.sudip.sector.agritech

import kotlinx.serialization.Serializable
import np.com.sudip.core.math.FixedDecimal
import np.com.sudip.core.math.JournalEntry
import np.com.sudip.core.math.JournalLine
import np.com.sudip.core.math.Money
import np.com.sudip.core.math.RoundingMode
import np.com.sudip.core.math.VoucherType
import np.com.sudip.plugin.api.EconomicEvent
import np.com.sudip.plugin.api.ExtensionManifest
import np.com.sudip.plugin.api.ExtensionPermission
import np.com.sudip.plugin.api.SectorModuleProvider

@Serializable
data class MilkCollectionRecord(
    val receiptId: String,
    val farmerId: String,
    val bsDate: String,
    val adDate: String,
    val liters: FixedDecimal,
    val fatPercent: FixedDecimal,
    val snfPercent: FixedDecimal,
    val baseRatePerFatUnit: Money,
    val inputCreditDeduction: Money = Money.ZERO_NPR,
)

@Serializable
data class ColdStorageReading(
    val batchId: String,
    val tempCelsius: FixedDecimal,
    val humidityPercent: FixedDecimal,
    val maxSafeTempCelsius: FixedDecimal,
    val maxSafeHumidityPercent: FixedDecimal,
) {
    val isSpoilageRisk: Boolean
        get() = tempCelsius > maxSafeTempCelsius || humidityPercent > maxSafeHumidityPercent
}

class AgriTechModule : SectorModuleProvider {
    override val manifest = ExtensionManifest(
        id = "np.com.sudip.sector.agritech",
        name = "AgriTech & Cooperative Supply Chain",
        version = "1.0.0",
        author = "SUDIP Contributors",
        requiredPermissions = setOf(ExtensionPermission.PROVIDE_SECTOR_MODULE),
    )

    override val sectorId: String = "agritech"
    override val sectorNameEn: String = "AgriTech & Cooperative Supply"
    override val sectorNameNe: String = "कृषि तथा सहकारी आपूर्ति"

    /**
     * Quality-grade pricing: Gross = liters * ((fat * 0.6 + snf * 0.4) * baseRatePerFatUnit)
     * Deducts farm input credit and posts balanced Inventory Dr, Farmer Payable Cr, Input AR Cr.
     */
    fun recordMilkCollection(rec: MilkCollectionRecord): Pair<Money, JournalEntry> {
        val qualityIndex = (rec.fatPercent * FixedDecimal.parse("0.6")) + (rec.snfPercent * FixedDecimal.parse("0.4"))
        val grossPaisa = FixedDecimal.fromScaled(rec.baseRatePerFatUnit.paisa, 0)
            .times(qualityIndex)
            .times(rec.liters)
            .roundToLong(0, RoundingMode.HALF_UP)
        val gross = Money(grossPaisa, rec.baseRatePerFatUnit.currency)
        val netPayable = (gross - rec.inputCreditDeduction).let {
            require(!it.isNegative()) { "Input credit deduction exceeds gross milk value" }
            it
        }

        val lines = mutableListOf(
            JournalLine("1200", debit = gross, narration = "Raw milk inventory ${rec.receiptId}"),
        )
        if (netPayable.isPositive()) {
            lines += JournalLine("2001", credit = netPayable, partyId = rec.farmerId, narration = "Farmer payable ${rec.farmerId}")
        }
        if (rec.inputCreditDeduction.isPositive()) {
            lines += JournalLine("1100", credit = rec.inputCreditDeduction, partyId = rec.farmerId, narration = "Input credit recovery")
        }

        val entry = JournalEntry(
            id = "GL-${rec.receiptId}",
            voucherNumber = rec.receiptId,
            voucherType = VoucherType.PURCHASE,
            sectorId = sectorId,
            bsDate = rec.bsDate,
            adDate = rec.adDate,
            narration = "Milk collection ${rec.liters.toPlainString()}L (Fat ${rec.fatPercent.toPlainString()}%, SNF ${rec.snfPercent.toPlainString()}%)",
            lines = lines,
        )
        return netPayable to entry
    }

    fun calculatePatronageDividends(
        totalDistributableSurplus: Money,
        farmerVolumesKgOrLiters: Map<String, Long>,
    ): Map<String, Money> {
        val keys = farmerVolumesKgOrLiters.keys.toList()
        val weights = keys.map { farmerVolumesKgOrLiters.getValue(it) }
        val shares = totalDistributableSurplus.allocateProRata(weights)
        return keys.zip(shares).toMap()
    }

    override fun toJournalEntry(event: EconomicEvent): JournalEntry = JournalEntry(
        id = "GL-${event.eventId}",
        voucherNumber = event.eventId,
        voucherType = VoucherType.PURCHASE,
        sectorId = sectorId,
        bsDate = event.bsDate,
        adDate = event.adDate,
        narration = event.description,
        lines = listOf(
            JournalLine("1200", debit = event.amount, narration = event.description),
            JournalLine("2001", credit = event.amount, narration = event.description),
        ),
    )
}
