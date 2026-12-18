package np.com.sudip.sector.education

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
data class SubjectScore(
    val subjectCode: String,
    val subjectName: String,
    val creditHours: Int,
    val marksObtainedOutOf100: Int,
) {
    fun gradePoint(): FixedDecimal = when {
        marksObtainedOutOf100 >= 90 -> FixedDecimal.parse("4.0")
        marksObtainedOutOf100 >= 80 -> FixedDecimal.parse("3.6")
        marksObtainedOutOf100 >= 70 -> FixedDecimal.parse("3.2")
        marksObtainedOutOf100 >= 60 -> FixedDecimal.parse("2.8")
        marksObtainedOutOf100 >= 50 -> FixedDecimal.parse("2.4")
        marksObtainedOutOf100 >= 40 -> FixedDecimal.parse("2.0")
        marksObtainedOutOf100 >= 35 -> FixedDecimal.parse("1.6")
        else -> FixedDecimal.ZERO
    }

    fun letterGrade(): String = when {
        marksObtainedOutOf100 >= 90 -> "A+"
        marksObtainedOutOf100 >= 80 -> "A"
        marksObtainedOutOf100 >= 70 -> "B+"
        marksObtainedOutOf100 >= 60 -> "B"
        marksObtainedOutOf100 >= 50 -> "C+"
        marksObtainedOutOf100 >= 40 -> "C"
        marksObtainedOutOf100 >= 35 -> "D"
        else -> "NG"
    }
}

@Serializable
data class StudentFeeReceipt(
    val receiptNo: String,
    val studentId: String,
    val bsDate: String,
    val adDate: String,
    val grossTuitionFee: Money,
    val scholarshipDiscount: Money = Money.ZERO_NPR,
    val libraryLateFine: Money = Money.ZERO_NPR,
)

class EducationModule : SectorModuleProvider {
    override val manifest = ExtensionManifest(
        id = "np.com.sudip.sector.education",
        name = "Education & Vocational Campus",
        version = "1.0.0",
        author = "SUDIP Contributors",
        requiredPermissions = setOf(ExtensionPermission.PROVIDE_SECTOR_MODULE),
    )

    override val sectorId: String = "education"
    override val sectorNameEn: String = "Education & Vocational Campus"
    override val sectorNameNe: String = "शिक्षा तथा प्राविधिक क्याम्पस"

    /**
     * NEB / SEE 4.0 GPA weighted by credit hours.
     */
    fun calculateNebGpa(subjects: List<SubjectScore>): FixedDecimal {
        require(subjects.isNotEmpty()) { "Subjects must not be empty" }
        var totalCredits = 0L
        var weightedGp = FixedDecimal.ZERO
        for (s in subjects) {
            totalCredits += s.creditHours
            weightedGp += s.gradePoint() * FixedDecimal.fromLong(s.creditHours.toLong())
        }
        return weightedGp.divide(FixedDecimal.fromLong(totalCredits), 2, RoundingMode.HALF_UP)
    }

    fun postFeeReceipt(receipt: StudentFeeReceipt): JournalEntry {
        val netTuition = (receipt.grossTuitionFee - receipt.scholarshipDiscount).let {
            require(!it.isNegative()) { "Scholarship exceeds tuition" }
            it
        }
        val totalCash = netTuition + receipt.libraryLateFine
        val lines = mutableListOf(
            JournalLine("1002", debit = totalCash, partyId = receipt.studentId, narration = "Student fee ${receipt.receiptNo}"),
            JournalLine("4010", credit = netTuition, narration = "Net tuition fee ${receipt.receiptNo}"),
        )
        if (receipt.libraryLateFine.isPositive()) {
            lines += JournalLine("4010", credit = receipt.libraryLateFine, narration = "Library late fine")
        }
        return JournalEntry(
            id = "GL-${receipt.receiptNo}",
            voucherNumber = receipt.receiptNo,
            voucherType = VoucherType.RECEIPT,
            sectorId = sectorId,
            bsDate = receipt.bsDate,
            adDate = receipt.adDate,
            narration = "Student Fee Receipt ${receipt.receiptNo}",
            lines = lines,
        )
    }

    override fun toJournalEntry(event: EconomicEvent): JournalEntry = JournalEntry(
        id = "GL-${event.eventId}",
        voucherNumber = event.eventId,
        voucherType = VoucherType.RECEIPT,
        sectorId = sectorId,
        bsDate = event.bsDate,
        adDate = event.adDate,
        narration = event.description,
        lines = listOf(
            JournalLine("1002", debit = event.amount, narration = event.description),
            JournalLine("4010", credit = event.amount, narration = event.description),
        ),
    )
}
