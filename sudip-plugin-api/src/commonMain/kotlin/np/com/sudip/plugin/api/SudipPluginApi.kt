package np.com.sudip.plugin.api

import kotlinx.serialization.Serializable
import np.com.sudip.core.i18n.LanguagePack
import np.com.sudip.core.math.JournalEntry
import np.com.sudip.core.math.Money

@Serializable
enum class ExtensionPermission {
    READ_LEDGER,
    HOOK_VOUCHER_LIFECYCLE,
    PROVIDE_TAX_RULES,
    PROVIDE_SECTOR_MODULE,
    ACCESS_HARDWARE_BRIDGE,
    PARSE_BANK_FEED,
    EXPORT_BI_SINK,
    PROVIDE_LANGUAGE_PACK,
    PROVIDE_CUSTOM_REPORT,
}

@Serializable
data class ExtensionManifest(
    val id: String,
    val name: String,
    val version: String,
    val apiVersion: String = "1.0.0",
    val author: String,
    val requiredPermissions: Set<ExtensionPermission>,
)

interface SudipExtension {
    val manifest: ExtensionManifest
    fun onRegister() {}
}

@Serializable
data class EconomicEvent(
    val eventId: String,
    val sectorId: String,
    val eventType: String,
    val bsDate: String,
    val adDate: String,
    val description: String,
    val amount: Money,
    val metadata: Map<String, String> = emptyMap(),
)

interface SectorModuleProvider : SudipExtension {
    val sectorId: String
    val sectorNameEn: String
    val sectorNameNe: String
    fun toJournalEntry(event: EconomicEvent): JournalEntry
}

interface VoucherLifecycleHook : SudipExtension {
    fun beforePost(entry: JournalEntry): JournalEntry = entry
    fun afterPost(entry: JournalEntry) {}
}

@Serializable
data class TaxBreakdownLine(
    val taxName: String,
    val ratePercentString: String,
    val taxAmount: Money,
)

@Serializable
data class TaxComputationResult(
    val taxableAmount: Money,
    val lines: List<TaxBreakdownLine>,
    val totalTax: Money,
    val grandTotal: Money,
)

interface TaxRuleEngine : SudipExtension {
    val regimeCode: String
    fun computeTax(
        taxableAmount: Money,
        categoryCode: String,
        isInterStateOrExport: Boolean = false,
    ): TaxComputationResult
}

interface HardwareBridge : SudipExtension {
    fun parseScaleWeightGrams(rawFrame: ByteArray): Long
    fun buildEscPosReceipt(
        businessName: String,
        invoiceNo: String,
        bsDate: String,
        lines: List<Pair<String, Money>>,
        total: Money,
        paperWidthMm: Int = 80,
    ): ByteArray
}

@Serializable
data class BankFeedTransaction(
    val dateIso: String,
    val reference: String,
    val description: String,
    val debit: Money,
    val credit: Money,
)

interface BankFeedParser : SudipExtension {
    val formatName: String
    fun parse(rawContent: String, currency: String = "NPR"): List<BankFeedTransaction>
}

interface BiExportSink : SudipExtension {
    val sinkName: String
    fun publishBatch(tableName: String, rowsJson: List<String>): Boolean
}

interface LanguagePackProvider : SudipExtension {
    fun provideLanguagePack(): LanguagePack
}

interface CustomReportProvider : SudipExtension {
    val reportId: String
    val reportTitle: String
    fun generateMarkdown(entries: List<JournalEntry>): String
}

/**
 * Store-Policy Compliant Extension Registry.
 * - Android/iOS: compile-time Gradle module registration + declarative JSON/Webhook adapters
 * - Desktop JVM: dynamic ServiceLoader .jar loading + compile-time registration
 * - Web: ES/Wasm module registration
 */
class ExtensionRegistry {
    private val extensions = linkedMapOf<String, SudipExtension>()

    fun register(extension: SudipExtension, grantedPermissions: Set<ExtensionPermission> = extension.manifest.requiredPermissions) {
        val missing = extension.manifest.requiredPermissions - grantedPermissions
        require(missing.isEmpty()) {
            "Extension ${extension.manifest.id} missing permissions: $missing"
        }
        extensions[extension.manifest.id] = extension
        extension.onRegister()
    }

    fun all(): List<SudipExtension> = extensions.values.toList()
    inline fun <reified T : SudipExtension> findByType(): List<T> = all().filterIsInstance<T>()
}
