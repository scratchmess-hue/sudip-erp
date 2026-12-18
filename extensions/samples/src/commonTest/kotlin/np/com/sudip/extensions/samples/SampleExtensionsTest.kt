package np.com.sudip.extensions.samples

import np.com.sudip.core.math.JournalEntry
import np.com.sudip.core.math.JournalLine
import np.com.sudip.core.math.Money
import np.com.sudip.core.math.VoucherType
import np.com.sudip.plugin.api.ExtensionRegistry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SampleExtensionsTest {

    @Test
    fun allThreeSampleExtensionsExecuteAndVerify() {
        val registry = ExtensionRegistry()
        val gst = GstInternationalTaxExtension()
        val hw = BluetoothScaleAndThermalPrinterExtension()
        val webhook = WebhookErpSyncExtension()

        registry.register(gst)
        registry.register(hw)
        registry.register(webhook)

        // 1. GST Intra-state 18% -> 9% CGST + 9% SGST
        val gstRes = gst.computeTax(Money.of(10_000, 0, "INR"), "STANDARD_18", isInterStateOrExport = false)
        assertEquals(2, gstRes.lines.size)
        assertEquals(Money.of(900, 0, "INR"), gstRes.lines[0].taxAmount)
        assertEquals(Money.of(11_800, 0, "INR"), gstRes.grandTotal)

        // 2. Hardware Bridge: Scale + ESC/POS receipt
        val grams = hw.parseScaleWeightGrams("ST,GS,+0012.450kg\r\n".encodeToByteArray())
        assertEquals(12_450L, grams)
        val escPos = hw.buildEscPosReceipt(
            businessName = "Himalaya Mart",
            invoiceNo = "INV-101",
            bsDate = "2083-04-01",
            lines = listOf("Basmati Rice" to Money.npr(2_500)),
            total = Money.npr(2_500),
            paperWidthMm = 58,
        )
        assertEquals(0x1B.toByte(), escPos[0])
        assertEquals(0x40.toByte(), escPos[1])
        assertTrue(escPos.decodeToString().contains("Himalaya Mart"))

        // 3. Webhook Sync Bridge
        val entry = JournalEntry(
            id = "JV-W1", voucherNumber = "SI-101", voucherType = VoucherType.SALES,
            sectorId = "accounting-erp", bsDate = "2083-04-01", adDate = "2026-07-17",
            narration = "POS Sale",
            lines = listOf(JournalLine("1001", debit = Money.npr(2_500)), JournalLine("4001", credit = Money.npr(2_500))),
        )
        webhook.afterPost(entry)
        assertEquals(1, webhook.pendingOutbox().size)
        assertTrue(webhook.publishBatch("fact_gl_entries", listOf("""{"id":"1"}""")))
        assertEquals(2, webhook.pendingOutbox().size)
    }
}
