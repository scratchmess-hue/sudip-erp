package np.com.sudip.core.i18n

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlin.test.Test
import kotlin.test.assertEquals

class CalendarAndI18nTest {

    @Test
    fun bsAdRoundTripAcrossAllDays2000To2100() {
        var currentAd = BikramSambatCalendar.ANCHOR_AD
        for (offset in 0 until BikramSambatCalendar.TOTAL_SUPPORTED_DAYS) {
            val bs = BikramSambatCalendar.adToBs(currentAd)
            val roundTripAd = BikramSambatCalendar.bsToAd(bs)
            assertEquals(currentAd, roundTripAd, "Failed round-trip at offset=$offset bs=$bs")
            currentAd = currentAd.plus(1, DateTimeUnit.DAY)
        }
        assertEquals(36891, BikramSambatCalendar.TOTAL_SUPPORTED_DAYS)
    }

    @Test
    fun fiscalYearAndFormatting() {
        val shrawan1 = BsDate(2083, 4, 1)
        assertEquals("2083/84", shrawan1.fiscalYearLabel())
        val ashadhEnd = BsDate(2084, 3, 31)
        assertEquals("2083/84", ashadhEnd.fiscalYearLabel())

        val formattedSouthAsian = NumberFormatter.formatMoney(
            paisa = 123_456_789L,
            currency = "NPR",
            grouping = NumberGroupingStyle.SOUTH_ASIAN_LAKH_CRORE,
            useDevanagariDigits = true,
            useNepaliSymbol = true,
        )
        assertEquals("रु. १२,३४,५६७.८९", formattedSouthAsian)

        val formattedIntl = NumberFormatter.formatMoney(
            paisa = 123_456_789L,
            currency = "NPR",
            grouping = NumberGroupingStyle.INTERNATIONAL_MILLION_BILLION,
            useDevanagariDigits = false,
            useNepaliSymbol = false,
        )
        assertEquals("NPR 1,234,567.89", formattedIntl)
    }

    @Test
    fun runtimeLanguageSwitchingAndExternalPack() {
        assertEquals("Money In", LocalizationRegistry.translate("en-US", "action.money_in"))
        assertEquals("पैसा आयो", LocalizationRegistry.translate("ne-NP", "action.money_in"))
        assertEquals("धेबा वल", LocalizationRegistry.translate("new-NP", "action.money_in"))

        val customJson = """
            {"localeCode":"mai-NP","displayName":"मैथिली","isRtl":false,"strings":{"action.money_in":"पाइ आयल"}}
        """.trimIndent()
        LocalizationRegistry.loadPackFromJson(customJson)
        assertEquals("पाइ आयल", LocalizationRegistry.translate("mai-NP", "action.money_in"))
    }
}
