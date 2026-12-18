package np.com.sudip.sector.energy

import kotlinx.serialization.Serializable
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
data class UtilityMeterBill(
    val billNo: String,
    val consumerId: String,
    val bsDate: String,
    val adDate: String,
    val consumedKwh: Long,
    val netExportedKwh: Long = 0L,
    val energyCharge: Money,
    val vatAmount: Money,
    val totalPayable: Money,
)

class EnergyUtilityModule : SectorModuleProvider {
    override val manifest = ExtensionManifest(
        id = "np.com.sudip.sector.energy",
        name = "Hydropower, Microgrid & Utility",
        version = "1.0.0",
        author = "SUDIP Contributors",
        requiredPermissions = setOf(ExtensionPermission.PROVIDE_SECTOR_MODULE),
    )

    override val sectorId: String = "energy-utility"
    override val sectorNameEn: String = "Hydropower, Microgrid & Utility"
    override val sectorNameNe: String = "जलविद्युत, माइक्रोग्रिड र उपयोगिता"

    /**
     * Tiered kWh block tariff + 5% VAT for consumption above 50 units (FY 2083/84 rule).
     */
    fun generateMeterBill(
        billNo: String,
        consumerId: String,
        bsDate: String,
        adDate: String,
        consumedKwh: Long,
        exportedKwh: Long = 0L,
    ): Pair<UtilityMeterBill, JournalEntry> {
        val netKwh = (consumedKwh - exportedKwh).coerceAtLeast(0L)
        // Tiered blocks: 0-20 @ NPR 3.00, 21-50 @ NPR 6.50, 51-150 @ NPR 8.00, >150 @ NPR 10.50
        var rem = netKwh
        var energyPaisa = 0L
        val b1 = minOf(rem, 20L); rem -= b1; energyPaisa += b1 * 300L
        val b2 = minOf(rem, 30L); rem -= b2; energyPaisa += b2 * 650L
        val b3 = minOf(rem, 100L); rem -= b3; energyPaisa += b3 * 800L
        if (rem > 0L) energyPaisa += rem * 1050L

        val energyCharge = Money(energyPaisa, "NPR")
        val vatRate = if (netKwh > 50L) VatRate.SPECIAL_5 else VatRate.EXEMPT
        val vatRes = TaxAndSectorMathEngine.calculateVat(energyCharge, vatRate, isDigitalPayment = false)

        val bill = UtilityMeterBill(
            billNo = billNo,
            consumerId = consumerId,
            bsDate = bsDate,
            adDate = adDate,
            consumedKwh = consumedKwh,
            netExportedKwh = exportedKwh,
            energyCharge = energyCharge,
            vatAmount = vatRes.netVatPayable,
            totalPayable = vatRes.totalInvoiceAmount,
        )

        val lines = mutableListOf(
            JournalLine("1100", debit = bill.totalPayable, partyId = consumerId, narration = "Utility Bill $billNo ($netKwh kWh)"),
            JournalLine("4010", credit = energyCharge, narration = "Electricity sales $billNo"),
        )
        if (bill.vatAmount.isPositive()) {
            lines += JournalLine("2100", credit = bill.vatAmount, narration = "5% Electricity VAT $billNo")
        }

        val entry = JournalEntry(
            id = "GL-$billNo",
            voucherNumber = billNo,
            voucherType = VoucherType.SALES,
            sectorId = sectorId,
            bsDate = bsDate,
            adDate = adDate,
            narration = "Utility meter bill $billNo ($netKwh kWh)",
            lines = lines,
        )
        return bill to entry
    }

    fun technicalAndCommercialLossPct(generatedKwh: FixedDecimal, billedKwh: FixedDecimal): FixedDecimal =
        TaxAndSectorMathEngine.calculateUtilityLossPercent(generatedKwh, billedKwh)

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
