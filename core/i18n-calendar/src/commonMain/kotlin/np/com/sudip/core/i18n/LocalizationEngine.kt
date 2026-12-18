package np.com.sudip.core.i18n

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
enum class NumberGroupingStyle {
    SOUTH_ASIAN_LAKH_CRORE,
    INTERNATIONAL_MILLION_BILLION,
}

@Serializable
data class LanguagePack(
    val localeCode: String,
    val displayName: String,
    val isRtl: Boolean = false,
    val strings: Map<String, String>,
)

object NumberFormatter {
    private val DEVANAGARI_DIGITS = charArrayOf('०', '१', '२', '३', '४', '५', '६', '७', '८', '९')

    fun toDevanagariDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            if (ch in '0'..'9') {
                sb.append(DEVANAGARI_DIGITS[ch - '0'])
            } else {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun formatMoney(
        paisa: Long,
        currency: String = "NPR",
        grouping: NumberGroupingStyle = NumberGroupingStyle.SOUTH_ASIAN_LAKH_CRORE,
        useDevanagariDigits: Boolean = false,
        useNepaliSymbol: Boolean = false,
    ): String {
        val negative = paisa < 0L
        val absPaisa = if (negative) -paisa else paisa
        val major = absPaisa / 100L
        val minor = (absPaisa % 100L).toString().padStart(2, '0')
        val groupedMajor = when (grouping) {
            NumberGroupingStyle.SOUTH_ASIAN_LAKH_CRORE -> groupSouthAsian(major.toString())
            NumberGroupingStyle.INTERNATIONAL_MILLION_BILLION -> groupInternational(major.toString())
        }
        val numStr = "$groupedMajor.$minor"
        val finalNum = if (useDevanagariDigits) toDevanagariDigits(numStr) else numStr
        val prefix = if (useNepaliSymbol && currency == "NPR") "रु." else currency
        return if (negative) "-$prefix $finalNum" else "$prefix $finalNum"
    }

    private fun groupSouthAsian(digits: String): String {
        if (digits.length <= 3) return digits
        val lastThree = digits.substring(digits.length - 3)
        val rest = digits.substring(0, digits.length - 3)
        val sb = StringBuilder()
        var count = 0
        for (i in rest.length - 1 downTo 0) {
            sb.append(rest[i])
            count++
            if (count == 2 && i > 0) {
                sb.append(',')
                count = 0
            }
        }
        return sb.reverse().toString() + "," + lastThree
    }

    private fun groupInternational(digits: String): String {
        val sb = StringBuilder()
        var count = 0
        for (i in digits.length - 1 downTo 0) {
            sb.append(digits[i])
            count++
            if (count == 3 && i > 0) {
                sb.append(',')
                count = 0
            }
        }
        return sb.reverse().toString()
    }
}

/**
 * Runtime zero-restart multilingual registry with bundled English (en-US), Nepali (ne-NP),
 * plus starter packs for Hindi (hi-IN) and Nepal Bhasa (new-NP), and external JSON pack loading.
 */
object LocalizationRegistry {
    private val json = Json { ignoreUnknownKeys = true }
    private val packs = linkedMapOf<String, LanguagePack>()

    fun registerPack(pack: LanguagePack) {
        packs[pack.localeCode] = pack
    }

    fun loadPackFromJson(jsonText: String): LanguagePack {
        val pack = json.decodeFromString(LanguagePack.serializer(), jsonText)
        registerPack(pack)
        return pack
    }

    fun availableLocales(): List<LanguagePack> = packs.values.toList()

    fun translate(localeCode: String, key: String, vararg args: Pair<String, String>): String {
        val pack = packs[localeCode] ?: ENGLISH_PACK
        var text = pack.strings[key] ?: ENGLISH_PACK.strings[key] ?: key
        for ((k, v) in args) {
            text = text.replace("{$k}", v)
        }
        return text
    }

    val ENGLISH_PACK = LanguagePack(
        localeCode = "en-US",
        displayName = "English",
        strings = mapOf(
            "app.title" to "SUDIP — Smart Unified Digital Integrated Platform",
            "mode.simple" to "Simple Mode",
            "mode.pro" to "Pro / Auditor Mode",
            "action.money_in" to "Money In",
            "action.money_out" to "Money Out",
            "action.make_bill" to "Make Bill",
            "action.who_owes_me" to "Who Owes Me",
            "action.who_i_owe" to "Who I Owe",
            "action.my_stock" to "My Stock",
            "action.my_staff" to "My Staff",
            "action.business_health" to "Business Health",
            "demo.try" to "Try Demo Business",
            "audit.verify" to "Verify Ledger Integrity",
            "audit.binder" to "Export CA Audit Binder",
            "health.safe_profit" to "You made {profit} profit this month — safe to pay rent",
            "sector.accounting" to "Accounting, ERP, Tax & Payroll",
            "sector.agritech" to "AgriTech & Cooperative Supply",
            "sector.healthcare" to "Healthcare & Rural Tele-Clinic",
            "sector.logistics" to "Logistics, Freight & Customs",
            "sector.energy" to "Hydropower, Microgrid & Utility",
            "sector.hospitality" to "Hospitality, Trekking & Homestay",
            "sector.education" to "Education & Vocational Campus",
            "sector.construction" to "Civil Construction & BOQ",
            "sector.cooperative" to "Microfinance & Cooperative",
        ),
    )

    val NEPALI_PACK = LanguagePack(
        localeCode = "ne-NP",
        displayName = "नेपाली",
        strings = mapOf(
            "app.title" to "सुदीप — एकीकृत आर्थिक तथा ९-क्षेत्रीय प्रणाली",
            "mode.simple" to "सरल मोड",
            "mode.pro" to "प्रो / लेखापरीक्षक मोड",
            "action.money_in" to "पैसा आयो",
            "action.money_out" to "पैसा गयो",
            "action.make_bill" to "बिल बनाउनुहोस्",
            "action.who_owes_me" to "उधारो लिने",
            "action.who_i_owe" to "तिर्न बाँकी",
            "action.my_stock" to "स्टक",
            "action.my_staff" to "कर्मचारी",
            "action.business_health" to "व्यापार अवस्था",
            "demo.try" to "डेमो व्यापार चलाउनुहोस्",
            "audit.verify" to "खाता अखण्डता जाँच्नुहोस्",
            "audit.binder" to "सीए अडिट बाइन्डर निर्यात",
            "health.safe_profit" to "यो महिना तपाईंले {profit} नाफा कमाउनुभयो — भाडा तिर्न सुरक्षित छ",
            "sector.accounting" to "लेखा, इआरपी, कर र तलब",
            "sector.agritech" to "कृषि तथा सहकारी आपूर्ति",
            "sector.healthcare" to "स्वास्थ्य तथा ग्रामीण क्लिनिक",
            "sector.logistics" to "ढुवानी, फ्रेट र भन्सार",
            "sector.energy" to "जलविद्युत, माइक्रोग्रिड र उपयोगिता",
            "sector.hospitality" to "होटल, ट्रेकिङ र होमस्टे",
            "sector.education" to "शिक्षा तथा प्राविधिक क्याम्पस",
            "sector.construction" to "निर्माण तथा बीओक्यू",
            "sector.cooperative" to "लघुवित्त तथा बचत सहकारी",
        ),
    )

    val HINDI_STARTER_PACK = LanguagePack(
        localeCode = "hi-IN",
        displayName = "हिन्दी",
        strings = mapOf(
            "app.title" to "सुदीप — एकीकृत आर्थिक एवं ९-क्षेत्रीय ईआरपी",
            "mode.simple" to "सरल मोड",
            "mode.pro" to "प्रो / ऑडिटर मोड",
            "action.money_in" to "पैसा आया",
            "action.money_out" to "पैसा गया",
            "action.make_bill" to "बिल बनाएं",
            "action.who_owes_me" to "लेनदारी",
            "action.who_i_owe" to "देनदारी",
            "action.my_stock" to "मेरा स्टॉक",
            "action.my_staff" to "मेरे कर्मचारी",
            "action.business_health" to "व्यापार स्वास्थ्य",
        ),
    )

    val NEPAL_BHASA_STARTER_PACK = LanguagePack(
        localeCode = "new-NP",
        displayName = "नेपाल भाषा",
        strings = mapOf(
            "app.title" to "सुदीप — एकीकृत आर्थिक प्रणाली",
            "mode.simple" to "अपुइगु मोड",
            "mode.pro" to "प्रो / लेखापरीक्षक मोड",
            "action.money_in" to "धेबा वल",
            "action.money_out" to "धेबा वन",
            "action.make_bill" to "बिल दयेकेगु",
            "action.who_owes_me" to "त्याः कायेगु",
            "action.who_i_owe" to "त्याः बीगु",
            "action.my_stock" to "सामान स्टक",
            "action.my_staff" to "ज्यामिपिं",
            "action.business_health" to "बनेज्या अवस्था",
        ),
    )

    init {
        registerPack(ENGLISH_PACK)
        registerPack(NEPALI_PACK)
        registerPack(HINDI_STARTER_PACK)
        registerPack(NEPAL_BHASA_STARTER_PACK)
    }
}
