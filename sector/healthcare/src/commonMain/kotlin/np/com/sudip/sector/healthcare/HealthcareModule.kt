package np.com.sudip.sector.healthcare

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import np.com.sudip.core.math.JournalEntry
import np.com.sudip.core.math.JournalLine
import np.com.sudip.core.math.Money
import np.com.sudip.core.math.VoucherType
import np.com.sudip.plugin.api.EconomicEvent
import np.com.sudip.plugin.api.ExtensionManifest
import np.com.sudip.plugin.api.ExtensionPermission
import np.com.sudip.plugin.api.SectorModuleProvider

@Serializable
data class PharmacyBatch(
    val batchNo: String,
    val drugCode: String,
    val drugName: String,
    val qtyAvailable: Long,
    val expiryBsDate: String,
    val unitCost: Money,
    val unitSellingPrice: Money,
)

@Serializable
data class ClinicEncounter(
    val encounterId: String,
    val patientId: String,
    val patientName: String,
    val bsDate: String,
    val adDate: String,
    val diagnosisIcd10: String,
    val consultationFee: Money,
    val insuranceCoveredAmount: Money,
    val dispensedDrugCode: String,
    val dispensedQty: Long,
)

@Serializable
data class FhirEncounterBundle(
    val resourceType: String = "Bundle",
    val type: String = "collection",
    val encounterId: String,
    val patientReference: String,
    val diagnosisCode: String,
    val recordedDateAd: String,
)

class HealthcareModule : SectorModuleProvider {
    override val manifest = ExtensionManifest(
        id = "np.com.sudip.sector.healthcare",
        name = "Healthcare & Rural Tele-Clinic",
        version = "1.0.0",
        author = "SUDIP Contributors",
        requiredPermissions = setOf(ExtensionPermission.PROVIDE_SECTOR_MODULE),
    )

    override val sectorId: String = "healthcare"
    override val sectorNameEn: String = "Healthcare & Rural Tele-Clinic"
    override val sectorNameNe: String = "स्वास्थ्य तथा ग्रामीण क्लिनिक"

    private val json = Json { prettyPrint = false }

    /**
     * Enforces mandatory FEFO dispensing & blocks expired batches.
     * Posts patient cash + insurance AR Dr, Consultation + Pharmacy Revenue Cr, and COGS Dr / Inventory Cr.
     */
    fun recordEncounterAndDispense(
        encounter: ClinicEncounter,
        batches: List<PharmacyBatch>,
        currentBsDate: String,
    ): Pair<JournalEntry, FhirEncounterBundle> {
        val validBatches = batches
            .filter { it.drugCode == encounter.dispensedDrugCode && it.qtyAvailable > 0L && it.expiryBsDate >= currentBsDate }
            .sortedBy { it.expiryBsDate }

        val available = validBatches.sumOf { it.qtyAvailable }
        require(available >= encounter.dispensedQty) {
            "FEFO Dispense Blocked: insufficient unexpired stock for ${encounter.dispensedDrugCode} (avail=$available, req=${encounter.dispensedQty})"
        }

        var rem = encounter.dispensedQty
        var cogsPaisa = 0L
        var pharmacyRevPaisa = 0L
        for (b in validBatches) {
            if (rem == 0L) break
            val take = minOf(rem, b.qtyAvailable)
            rem -= take
            cogsPaisa = Money.safeAdd(cogsPaisa, (b.unitCost * take).paisa)
            pharmacyRevPaisa = Money.safeAdd(pharmacyRevPaisa, (b.unitSellingPrice * take).paisa)
        }

        val c = encounter.consultationFee.currency
        val pharmacyRev = Money(pharmacyRevPaisa, c)
        val cogs = Money(cogsPaisa, c)
        val totalBill = encounter.consultationFee + pharmacyRev
        val patientCash = (totalBill - encounter.insuranceCoveredAmount).let {
            require(!it.isNegative()) { "Insurance coverage exceeds total bill" }
            it
        }

        val lines = mutableListOf<JournalLine>()
        if (patientCash.isPositive()) {
            lines += JournalLine("1001", debit = patientCash, partyId = encounter.patientId, narration = "Patient co-pay ${encounter.encounterId}")
        }
        if (encounter.insuranceCoveredAmount.isPositive()) {
            lines += JournalLine("1100", debit = encounter.insuranceCoveredAmount, partyId = "INSURANCE", narration = "Insurance claim ${encounter.encounterId}")
        }
        lines += JournalLine("4010", credit = encounter.consultationFee, narration = "Consultation fee")
        if (pharmacyRev.isPositive()) {
            lines += JournalLine("4001", credit = pharmacyRev, narration = "Pharmacy sales ${encounter.dispensedDrugCode}")
        }
        if (cogs.isPositive()) {
            lines += JournalLine("5001", debit = cogs, narration = "Pharmacy COGS (FEFO)")
            lines += JournalLine("1200", credit = cogs, narration = "Pharmacy inventory deduction")
        }

        val entry = JournalEntry(
            id = "GL-${encounter.encounterId}",
            voucherNumber = encounter.encounterId,
            voucherType = VoucherType.SALES,
            sectorId = sectorId,
            bsDate = encounter.bsDate,
            adDate = encounter.adDate,
            narration = "Clinic Encounter ${encounter.encounterId} (${encounter.diagnosisIcd10})",
            lines = lines,
        )
        val fhir = FhirEncounterBundle(
            encounterId = encounter.encounterId,
            patientReference = "Patient/${encounter.patientId}",
            diagnosisCode = encounter.diagnosisIcd10,
            recordedDateAd = encounter.adDate,
        )
        return entry to fhir
    }

    fun exportFhirJson(bundle: FhirEncounterBundle): String = json.encodeToString(bundle)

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
