package np.com.sudip.core.ai

import kotlinx.serialization.Serializable
import np.com.sudip.core.math.FixedDecimal
import np.com.sudip.core.math.JournalEntry
import np.com.sudip.core.math.MathTranscendentals
import np.com.sudip.core.math.Money
import np.com.sudip.core.math.NonCurrencyMath
import np.com.sudip.core.math.RoundingMode

@Serializable
enum class AnomalySeverity { INFO, WARNING, CRITICAL }

@Serializable
data class AuditAnomaly(
    val code: String,
    val severity: AnomalySeverity,
    val title: String,
    val description: String,
    val entityId: String,
)

@Serializable
data class BenfordResult(
    val sampleSize: Int,
    val chiSquared: FixedDecimal,
    val criticalValueP05: FixedDecimal,
    val isAnomalous: Boolean,
    val observedCounts: Map<Int, Int>,
)

@Serializable
data class CashFlowForecast(
    val currentCash: Money,
    val forecast30Days: Money,
    val forecast60Days: Money,
    val forecast90Days: Money,
    val net30DayDelta: Money,
    val net60DayDelta: Money,
    val net90DayDelta: Money,
)

@Serializable
data class ScheduledCashItem(
    val id: String,
    val dueInDays: Int,
    val amount: Money,
    val isInflow: Boolean,
)

@Serializable
data class VatItcClaim(
    val invoiceNo: String,
    val claimedItc: Money,
    val vendorReportedVat: Money,
)

@Serializable
data class StockAndMarginSnapshot(
    val itemCode: String,
    val quantityOnHand: Long,
    val sellingPrice: Money,
    val costPrice: Money,
)

/**
 * 100% Offline Deterministic Local AI Auditor.
 * Zero cloud dependency; zero PII leaves the device.
 */
object LocalAiAuditor {

    private val BENFORD_PROBS = doubleArrayOf(
        0.0,
        0.30103, 0.17609, 0.12494, 0.09691, 0.07918,
        0.06695, 0.05799, 0.05115, 0.04576,
    )

    fun detectDuplicateVouchers(entries: List<JournalEntry>): List<AuditAnomaly> {
        val seenByAmountAndType = mutableMapOf<String, MutableList<JournalEntry>>()
        val anomalies = mutableListOf<AuditAnomaly>()
        for (entry in entries) {
            val total = entry.totalDebit()
            val key = "${entry.voucherType}:${entry.bsDate}:${total.paisa}"
            val list = seenByAmountAndType.getOrPut(key) { mutableListOf() }
            if (list.isNotEmpty()) {
                anomalies += AuditAnomaly(
                    code = "DUP_VOUCHER",
                    severity = AnomalySeverity.WARNING,
                    title = "Potential duplicate ${entry.voucherType} voucher",
                    description = "${entry.voucherNumber} matches ${list.first().voucherNumber} on ${entry.bsDate} for ${total.toMajorString()}",
                    entityId = entry.id,
                )
            }
            list += entry
        }
        return anomalies
    }

    fun detectAfterHoursPostings(postingHoursUtc: Map<String, Int>): List<AuditAnomaly> {
        val anomalies = mutableListOf<AuditAnomaly>()
        for ((entryId, hour) in postingHoursUtc) {
            if (hour < 5 || hour >= 22) {
                anomalies += AuditAnomaly(
                    code = "AFTER_HOURS_POSTING",
                    severity = AnomalySeverity.INFO,
                    title = "After-hours ledger posting",
                    description = "Voucher $entryId was posted at hour $hour:00 (outside 05:00-22:00)",
                    entityId = entryId,
                )
            }
        }
        return anomalies
    }

    fun detectStockAndMarginAnomalies(snapshots: List<StockAndMarginSnapshot>): List<AuditAnomaly> {
        val anomalies = mutableListOf<AuditAnomaly>()
        for (s in snapshots) {
            if (s.quantityOnHand < 0L) {
                anomalies += AuditAnomaly(
                    code = "NEGATIVE_STOCK",
                    severity = AnomalySeverity.CRITICAL,
                    title = "Negative inventory detected",
                    description = "Item ${s.itemCode} has quantity ${s.quantityOnHand}",
                    entityId = s.itemCode,
                )
            }
            if (s.sellingPrice.isPositive() && s.costPrice > s.sellingPrice) {
                anomalies += AuditAnomaly(
                    code = "NEGATIVE_MARGIN",
                    severity = AnomalySeverity.WARNING,
                    title = "Selling below cost",
                    description = "Item ${s.itemCode} cost ${s.costPrice.toMajorString()} > selling ${s.sellingPrice.toMajorString()}",
                    entityId = s.itemCode,
                )
            }
        }
        return anomalies
    }

    fun detectVatItcMismatches(claims: List<VatItcClaim>): List<AuditAnomaly> {
        val anomalies = mutableListOf<AuditAnomaly>()
        for (claim in claims) {
            if (claim.claimedItc != claim.vendorReportedVat) {
                val diff = claim.claimedItc - claim.vendorReportedVat
                anomalies += AuditAnomaly(
                    code = "VAT_ITC_MISMATCH",
                    severity = AnomalySeverity.CRITICAL,
                    title = "VAT Input Tax Credit mismatch",
                    description = "Invoice ${claim.invoiceNo}: claimed ${claim.claimedItc.toMajorString()} vs vendor ${claim.vendorReportedVat.toMajorString()} (diff ${diff.toMajorString()})",
                    entityId = claim.invoiceNo,
                )
            }
        }
        return anomalies
    }

    @NonCurrencyMath
    fun benfordFirstDigitTest(amounts: List<Money>): BenfordResult {
        val counts = IntArray(10)
        var total = 0
        for (m in amounts) {
            val absPaisa = m.abs().paisa
            if (absPaisa <= 0L) continue
            val firstChar = (absPaisa / 100L).let { if (it > 0L) it.toString()[0] else absPaisa.toString()[0] }
            val digit = firstChar - '0'
            if (digit in 1..9) {
                counts[digit]++
                total++
            }
        }
        var chiSq = 0.0
        if (total > 0) {
            for (d in 1..9) {
                val expected = total * BENFORD_PROBS[d]
                val diff = counts[d] - expected
                chiSq += (diff * diff) / expected
            }
        }
        val chiScaled = kotlin.math.round(chiSq * 10000.0).toLong()
        val chiDecimal = FixedDecimal.fromScaled(chiScaled, 4)
        val critical = FixedDecimal.parse("15.5070")
        val obsMap = (1..9).associateWith { counts[it] }
        return BenfordResult(
            sampleSize = total,
            chiSquared = chiDecimal,
            criticalValueP05 = critical,
            isAnomalous = total >= 30 && chiDecimal > critical,
            observedCounts = obsMap,
        )
    }

    fun forecastCashFlow(
        currentCash: Money,
        scheduledItems: List<ScheduledCashItem>,
    ): CashFlowForecast {
        val c = currentCash.currency
        fun deltaUpTo(days: Int): Money {
            var net = 0L
            for (item in scheduledItems) {
                require(item.amount.currency == c) { "Currency mismatch" }
                if (item.dueInDays in 0..days) {
                    net = if (item.isInflow) {
                        Money.safeAdd(net, item.amount.paisa)
                    } else {
                        Money.safeSubtract(net, item.amount.paisa)
                    }
                }
            }
            return Money(net, c)
        }

        val d30 = deltaUpTo(30)
        val d60 = deltaUpTo(60)
        val d90 = deltaUpTo(90)
        return CashFlowForecast(
            currentCash = currentCash,
            forecast30Days = currentCash + d30,
            forecast60Days = currentCash + d60,
            forecast90Days = currentCash + d90,
            net30DayDelta = d30,
            net60DayDelta = d60,
            net90DayDelta = d90,
        )
    }
}
