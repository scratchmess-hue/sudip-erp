package np.com.sudip.core.ai

import np.com.sudip.core.math.JournalEntry
import np.com.sudip.core.math.JournalLine
import np.com.sudip.core.math.Money
import np.com.sudip.core.math.VoucherType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LocalAiAuditorTest {

    @Test
    fun detectsDuplicatesItcMismatchNegativeStockAndForecastsCashFlow() {
        val e1 = JournalEntry(
            id = "E1", voucherNumber = "PB-1", voucherType = VoucherType.PURCHASE,
            sectorId = "accounting-erp", bsDate = "2083-04-05", adDate = "2026-07-21",
            narration = "Purchase",
            lines = listOf(JournalLine("5001", debit = Money.npr(10_000)), JournalLine("1001", credit = Money.npr(10_000))),
        )
        val e2 = e1.copy(id = "E2", voucherNumber = "PB-2")
        val dups = LocalAiAuditor.detectDuplicateVouchers(listOf(e1, e2))
        assertEquals(1, dups.size)

        val itc = LocalAiAuditor.detectVatItcMismatches(
            listOf(VatItcClaim("INV-99", Money.npr(13_000), Money.npr(10_000)))
        )
        assertEquals(1, itc.size)

        val stock = LocalAiAuditor.detectStockAndMarginAnomalies(
            listOf(StockAndMarginSnapshot("RICE-25KG", -3L, Money.npr(2_200), Money.npr(2_400)))
        )
        assertEquals(2, stock.size)

        val forecast = LocalAiAuditor.forecastCashFlow(
            currentCash = Money.npr(500_000),
            scheduledItems = listOf(
                ScheduledCashItem("AR-1", 15, Money.npr(120_000), isInflow = true),
                ScheduledCashItem("AP-1", 20, Money.npr(80_000), isInflow = false),
                ScheduledCashItem("PDC-1", 45, Money.npr(200_000), isInflow = true),
                ScheduledCashItem("RENT-3", 75, Money.npr(50_000), isInflow = false),
            ),
        )
        assertEquals(Money.npr(540_000), forecast.forecast30Days)
        assertEquals(Money.npr(740_000), forecast.forecast60Days)
        assertEquals(Money.npr(690_000), forecast.forecast90Days)

        // Uniform digits (all starting with 9) should flag Benford anomaly
        val skewed = List(50) { Money.npr(9000L + it) }
        val benford = LocalAiAuditor.benfordFirstDigitTest(skewed)
        assertTrue(benford.isAnomalous)
        assertFalse(benford.observedCounts.isEmpty())
    }
}
