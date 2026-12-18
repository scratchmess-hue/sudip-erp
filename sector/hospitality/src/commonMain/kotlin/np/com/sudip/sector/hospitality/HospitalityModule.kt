package np.com.sudip.sector.hospitality

import kotlinx.serialization.Serializable
import np.com.sudip.core.math.FixedDecimal
import np.com.sudip.core.math.HospitalityMetrics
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
data class GuestFolio(
    val folioNo: String,
    val guestId: String,
    val timsPermitNo: String? = null,
    val nationalParkPermitNo: String? = null,
    val roomChargesNpr: Money,
    val fnbChargesNpr: Money,
    val fnbRecipeCostNpr: Money,
    val bsDate: String,
    val adDate: String,
    val isDigitalPayment: Boolean = true,
)

class HospitalityModule : SectorModuleProvider {
    override val manifest = ExtensionManifest(
        id = "np.com.sudip.sector.hospitality",
        name = "Hospitality, Trekking & Homestay",
        version = "1.0.0",
        author = "SUDIP Contributors",
        requiredPermissions = setOf(ExtensionPermission.PROVIDE_SECTOR_MODULE),
    )

    override val sectorId: String = "hospitality"
    override val sectorNameEn: String = "Hospitality, Trekking & Homestay"
    override val sectorNameNe: String = "होटल, ट्रेकिङ र होमस्टे"

    fun settleGuestFolio(folio: GuestFolio): JournalEntry {
        val taxable = folio.roomChargesNpr + folio.fnbChargesNpr
        val vat = TaxAndSectorMathEngine.calculateVat(taxable, VatRate.STANDARD_13, folio.isDigitalPayment)
        val total = vat.totalInvoiceAmount
        val lines = mutableListOf(
            JournalLine(if (folio.isDigitalPayment) "1002" else "1001", debit = total, partyId = folio.guestId, narration = "Guest folio ${folio.folioNo}"),
            JournalLine("4010", credit = folio.roomChargesNpr, narration = "Room revenue ${folio.folioNo}"),
            JournalLine("4001", credit = folio.fnbChargesNpr, narration = "F&B POS revenue ${folio.folioNo}"),
        )
        if (vat.netVatPayable.isPositive()) {
            lines += JournalLine("2100", credit = vat.netVatPayable, narration = "Hospitality VAT ${folio.folioNo}")
        }
        if (folio.fnbRecipeCostNpr.isPositive()) {
            lines += JournalLine("5001", debit = folio.fnbRecipeCostNpr, narration = "Kitchen recipe BoM COGS")
            lines += JournalLine("1200", credit = folio.fnbRecipeCostNpr, narration = "Kitchen stock deduction")
        }
        return JournalEntry(
            id = "GL-${folio.folioNo}",
            voucherNumber = folio.folioNo,
            voucherType = VoucherType.SALES,
            sectorId = sectorId,
            bsDate = folio.bsDate,
            adDate = folio.adDate,
            narration = "Guest Folio ${folio.folioNo} TIMS=${folio.timsPermitNo ?: "N/A"}",
            lines = lines,
        )
    }

    fun computeMetrics(
        roomRevenue: Money,
        roomsSold: Long,
        totalAvailableRooms: Long,
        foodCost: Money,
        foodRevenue: Money,
    ): HospitalityMetrics = TaxAndSectorMathEngine.calculateHospitalityMetrics(
        roomRevenue, roomsSold, totalAvailableRooms, foodCost, foodRevenue
    )

    override fun toJournalEntry(event: EconomicEvent): JournalEntry = JournalEntry(
        id = "GL-${event.eventId}",
        voucherNumber = event.eventId,
        voucherType = VoucherType.SALES,
        sectorId = sectorId,
        bsDate = event.bsDate,
        adDate = event.adDate,
        narration = event.description,
        lines = listOf(
            JournalLine("1001", debit = event.amount, narration = event.description),
            JournalLine("4010", credit = event.amount, narration = event.description),
        ),
    )
}
