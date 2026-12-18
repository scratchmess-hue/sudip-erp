package np.com.sudip.sector.accounting

import np.com.sudip.core.math.FixedDecimal
import np.com.sudip.core.math.GeneralLedger
import np.com.sudip.core.math.Money
import np.com.sudip.core.math.VatRate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AccountingSectorTest {

    @Test
    fun invoiceCreditNoteForexPayrollAndStockFifo() {
        val ledger = GeneralLedger("NPR")
        ledger.registerAccounts(StandardNepalChartOfAccounts.ALL)
        val mod = AccountingErpModule()

        // 1. Tax Invoice with QR digital VAT discount
        val (invEntry, cbms) = mod.postTaxInvoice(
            TaxInvoice(
                invoiceNo = "SI-1001",
                partyId = "P-1",
                partyPan = "601111111",
                bsDate = "2083-04-02",
                adDate = "2026-07-18",
                paymentMode = PaymentMode.QR_DIGITAL,
                lines = listOf(TaxInvoiceLine("SKU-1", "Laptop", 1, Money.npr(100_000), VatRate.STANDARD_13)),
            )
        )
        ledger.post(invEntry)
        assertEquals("11700.00", cbms.vatAmountNpr)
        assertEquals("1300.00", cbms.digitalVatDiscountNpr)

        // 2. Credit Note
        val cnEntry = mod.postCreditNote(
            creditNoteNo = "CN-1001",
            originalInvoiceNo = "SI-1001",
            partyId = "P-1",
            bsDate = "2083-04-03",
            adDate = "2026-07-19",
            taxableReturnNpr = Money.npr(10_000),
            vatReturnNpr = Money.npr(1_170),
        )
        ledger.post(cnEntry)

        // 3. Forex settlement (USD 1,000 booked @ 133.50, settled @ 135.00 -> Gain 1,500)
        val (fxRes, fxEntry) = mod.settleForeignCurrencyInvoice(
            invoiceNo = "EXP-1",
            partyId = "BUYER-US",
            foreignAmount = Money.of(1_000, 0, "USD"),
            bookingRate = FixedDecimal.parse("133.50"),
            settlementRate = FixedDecimal.parse("135.00"),
            bsDate = "2083-04-10",
            adDate = "2026-07-26",
        )
        ledger.post(fxEntry)
        assertEquals(Money.npr(1_500), fxRes.realizedGainOrLossNpr)

        // 4. Stock FIFO issue
        val batches = listOf(
            StockBatch("B1", "SKU-1", "Main", 5, Money.npr(80_000), "2083-01-01", "2086-01-01"),
            StockBatch("B2", "SKU-1", "Main", 5, Money.npr(85_000), "2083-02-01", "2086-02-01"),
        )
        val (cogs, remaining) = mod.issueStock(batches, 7, ValuationMethod.FIFO)
        // 5 * 80,000 + 2 * 85,000 = 400,000 + 170,000 = 570,000
        assertEquals(Money.npr(570_000), cogs)
        assertEquals(3L, remaining.sumOf { it.qtyAvailable })

        assertTrue(ledger.trialBalance().isBalanced)
    }
}
