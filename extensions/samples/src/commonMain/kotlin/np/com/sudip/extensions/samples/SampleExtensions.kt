package np.com.sudip.extensions.samples

import np.com.sudip.core.math.FixedDecimal
import np.com.sudip.core.math.JournalEntry
import np.com.sudip.core.math.Money
import np.com.sudip.core.math.RoundingMode
import np.com.sudip.plugin.api.BiExportSink
import np.com.sudip.plugin.api.ExtensionManifest
import np.com.sudip.plugin.api.ExtensionPermission
import np.com.sudip.plugin.api.HardwareBridge
import np.com.sudip.plugin.api.TaxBreakdownLine
import np.com.sudip.plugin.api.TaxComputationResult
import np.com.sudip.plugin.api.TaxRuleEngine
import np.com.sudip.plugin.api.VoucherLifecycleHook

/**
 * Sample Extension 1: Custom GST / International Tax Profile (CGST + SGST intra-state, IGST inter-state).
 */
class GstInternationalTaxExtension : TaxRuleEngine {
    override val manifest = ExtensionManifest(
        id = "np.com.sudip.ext.gst",
        name = "India GST / International Tax Profile",
        version = "1.0.0",
        author = "SUDIP Contributors",
        requiredPermissions = setOf(ExtensionPermission.PROVIDE_TAX_RULES),
    )

    override val regimeCode: String = "IN-GST"

    override fun computeTax(
        taxableAmount: Money,
        categoryCode: String,
        isInterStateOrExport: Boolean,
    ): TaxComputationResult {
        val totalRatePct = when (categoryCode.uppercase()) {
            "ESSENTIAL_5" -> 5
            "STANDARD_12" -> 12
            "STANDARD_18" -> 18
            "LUXURY_28" -> 28
            else -> 18
        }
        val lines = if (isInterStateOrExport) {
            val igst = taxableAmount.percent(FixedDecimal.fromLong(totalRatePct.toLong()), RoundingMode.HALF_UP)
            listOf(TaxBreakdownLine("IGST", "$totalRatePct%", igst))
        } else {
            val halfRate = FixedDecimal.fromLong(totalRatePct.toLong())
                .divide(FixedDecimal.fromLong(2), 2, RoundingMode.HALF_UP)
            val cgst = taxableAmount.percent(halfRate, RoundingMode.HALF_UP)
            val sgst = taxableAmount.percent(halfRate, RoundingMode.HALF_UP)
            listOf(
                TaxBreakdownLine("CGST", "${halfRate.toPlainString()}%", cgst),
                TaxBreakdownLine("SGST", "${halfRate.toPlainString()}%", sgst),
            )
        }
        val totalTax = Money.sum(lines.map { it.taxAmount }, taxableAmount.currency)
        return TaxComputationResult(
            taxableAmount = taxableAmount,
            lines = lines,
            totalTax = totalTax,
            grandTotal = taxableAmount + totalTax,
        )
    }
}

/**
 * Sample Extension 2: Bluetooth Scale & 58mm/80mm ESC/POS Thermal Printer Hardware Bridge.
 */
class BluetoothScaleAndThermalPrinterExtension : HardwareBridge {
    override val manifest = ExtensionManifest(
        id = "np.com.sudip.ext.hardware",
        name = "Bluetooth Scale & ESC/POS Thermal Printer Bridge",
        version = "1.0.0",
        author = "SUDIP Contributors",
        requiredPermissions = setOf(ExtensionPermission.ACCESS_HARDWARE_BRIDGE),
    )

    /**
     * Parses ASCII weight frames such as "ST,GS,+0012.450kg\r\n" or "WT:4500g" into integer grams.
     */
    override fun parseScaleWeightGrams(rawFrame: ByteArray): Long {
        val text = rawFrame.decodeToString().trim()
        val kgMatch = Regex("""([+-]?\d+(?:\.\d+)?)\s*kg""", RegexOption.IGNORE_CASE).find(text)
        if (kgMatch != null) {
            val dec = FixedDecimal.parse(kgMatch.groupValues[1]) * FixedDecimal.fromLong(1000)
            return dec.roundToLong(0, RoundingMode.HALF_UP)
        }
        val gMatch = Regex("""([+-]?\d+)\s*g""", RegexOption.IGNORE_CASE).find(text)
        if (gMatch != null) {
            return gMatch.groupValues[1].toLong()
        }
        throw IllegalArgumentException("Unrecognized scale frame: $text")
    }

    override fun buildEscPosReceipt(
        businessName: String,
        invoiceNo: String,
        bsDate: String,
        lines: List<Pair<String, Money>>,
        total: Money,
        paperWidthMm: Int,
    ): ByteArray {
        val cols = if (paperWidthMm <= 58) 32 else 48
        val sep = "-".repeat(cols)
        val sb = StringBuilder()
        sb.appendLine(businessName.take(cols))
        sb.appendLine("Bill: $invoiceNo  BS: $bsDate".take(cols))
        sb.appendLine(sep)
        for ((item, amt) in lines) {
            val amtStr = amt.toMajorString()
            val maxItem = (cols - amtStr.length - 1).coerceAtLeast(4)
            val label = item.take(maxItem).padEnd(cols - amtStr.length)
            sb.appendLine(label + amtStr)
        }
        sb.appendLine(sep)
        val totalStr = total.toMajorString()
        sb.appendLine("TOTAL".padEnd(cols - totalStr.length) + totalStr)
        sb.appendLine("\n\n")
        val initEscPos = byteArrayOf(0x1B, 0x40) // ESC @ initialize
        val cutEscPos = byteArrayOf(0x1D, 0x56, 0x41, 0x03) // GS V A partial cut
        return initEscPos + sb.toString().encodeToByteArray() + cutEscPos
    }
}

/**
 * Sample Extension 3: Custom Webhook & ERP Sync Bridge (Offline-queued).
 */
class WebhookErpSyncExtension(
    val endpointUrl: String = "https://erp.example.com/webhooks/sudip",
) : VoucherLifecycleHook, BiExportSink {
    override val manifest = ExtensionManifest(
        id = "np.com.sudip.ext.webhook",
        name = "Webhook & External ERP Sync Bridge",
        version = "1.0.0",
        author = "SUDIP Contributors",
        requiredPermissions = setOf(
            ExtensionPermission.HOOK_VOUCHER_LIFECYCLE,
            ExtensionPermission.EXPORT_BI_SINK,
        ),
    )

    override val sinkName: String = "WebhookQueueSink"
    private val queuedPayloads = mutableListOf<String>()

    override fun afterPost(entry: JournalEntry) {
        queuedPayloads += """{"event":"VOUCHER_POSTED","id":"${entry.id}","voucher":"${entry.voucherNumber}","sector":"${entry.sectorId}"}"""
    }

    override fun publishBatch(tableName: String, rowsJson: List<String>): Boolean {
        rowsJson.forEach { row ->
            queuedPayloads += """{"table":"$tableName","row":$row}"""
        }
        return true
    }

    fun pendingOutbox(): List<String> = queuedPayloads.toList()
    fun markFlushed() { queuedPayloads.clear() }
}
