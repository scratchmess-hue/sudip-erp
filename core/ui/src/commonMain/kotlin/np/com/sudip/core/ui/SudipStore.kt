package np.com.sudip.core.ui

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import np.com.sudip.core.ai.AuditAnomaly
import np.com.sudip.core.ai.BenfordResult
import np.com.sudip.core.ai.CashFlowForecast
import np.com.sudip.core.ai.LocalAiAuditor
import np.com.sudip.core.ai.ScheduledCashItem
import np.com.sudip.core.db.BackupArchiveEngine
import np.com.sudip.core.db.BackupEnvelope
import np.com.sudip.core.export.EnterpriseStarSchemaBundle
import np.com.sudip.core.export.ExportAndBiEngine
import np.com.sudip.core.i18n.BikramSambatCalendar
import np.com.sudip.core.i18n.BsDate
import np.com.sudip.core.i18n.LocalizationRegistry
import np.com.sudip.core.i18n.NumberFormatter
import np.com.sudip.core.i18n.NumberGroupingStyle
import np.com.sudip.core.math.BalanceSheetReport
import np.com.sudip.core.math.CustomsLandedCostResult
import np.com.sudip.core.math.DepreciationAndFinancingEngine
import np.com.sudip.core.math.EmiScheduleResult
import np.com.sudip.core.math.EvmMetrics
import np.com.sudip.core.math.FixedDecimal
import np.com.sudip.core.math.GeneralLedger
import np.com.sudip.core.math.JournalEntry
import np.com.sudip.core.math.JournalLine
import np.com.sudip.core.math.Money
import np.com.sudip.core.math.NepalAdditionTranche
import np.com.sudip.core.math.NepalPayrollInput
import np.com.sudip.core.math.NepalPayrollTaxResult
import np.com.sudip.core.math.NepalPoolAddition
import np.com.sudip.core.math.NepalPoolDepreciationResult
import np.com.sudip.core.math.NepalTaxDepreciationPool
import np.com.sudip.core.math.ProfitAndLossReport
import np.com.sudip.core.math.TaxAndSectorMathEngine
import np.com.sudip.core.math.TrialBalanceReport
import np.com.sudip.core.math.VatCalculationResult
import np.com.sudip.core.math.VatRate
import np.com.sudip.core.math.VoucherType
import np.com.sudip.sector.accounting.IrdCbmsPayload
import np.com.sudip.sector.accounting.AccountingErpModule
import np.com.sudip.sector.accounting.PaymentMode
import np.com.sudip.sector.accounting.StandardNepalChartOfAccounts
import np.com.sudip.sector.accounting.TaxInvoice
import np.com.sudip.sector.accounting.TaxInvoiceLine
import np.com.sudip.sector.agritech.AgriTechModule
import np.com.sudip.sector.agritech.MilkCollectionRecord
import np.com.sudip.sector.construction.ConstructionModule
import np.com.sudip.sector.construction.MeasurementBookEntry
import np.com.sudip.sector.cooperative.CooperativeModule
import np.com.sudip.sector.education.EducationModule
import np.com.sudip.sector.education.StudentFeeReceipt
import np.com.sudip.sector.energy.EnergyUtilityModule
import np.com.sudip.sector.healthcare.ClinicEncounter
import np.com.sudip.sector.healthcare.HealthcareModule
import np.com.sudip.sector.healthcare.PharmacyBatch
import np.com.sudip.sector.hospitality.GuestFolio
import np.com.sudip.sector.hospitality.HospitalityModule
import np.com.sudip.sector.logistics.ConsignmentNoteBillty
import np.com.sudip.sector.logistics.LogisticsModule

enum class AppLensMode { SIMPLE_GUIDED, PRO_AUDITOR }

data class SectorInfo(
    val id: String,
    val titleKey: String,
    val alwaysActive: Boolean = false,
)

@Serializable
data class CompanyProfile(
    val companyName: String = "SUDIP Ledger Books",
    val panVatNo: String = "",
    val address: String = "Kathmandu, Nepal",
    val phone: String = "",
    val signatoryName: String = "Authorized Signatory",
    val footerNote: String = "Prepared in accordance with NAS / NFRS",
    val logoBase64: String = "",
)

@Serializable
data class SudipBackupPayload(
    val profile: CompanyProfile,
    val entries: List<JournalEntry>,
    val activeSectors: Set<String>,
)

class SudipStore {
    val accounting = AccountingErpModule()
    val agriTech = AgriTechModule()
    val healthcare = HealthcareModule()
    val logistics = LogisticsModule()
    val energy = EnergyUtilityModule()
    val hospitality = HospitalityModule()
    val education = EducationModule()
    val construction = ConstructionModule()
    val cooperative = CooperativeModule()

    val allSectors: List<SectorInfo> = listOf(
        SectorInfo("accounting-erp", "sector.accounting", alwaysActive = true),
        SectorInfo("agritech", "sector.agritech"),
        SectorInfo("healthcare", "sector.healthcare"),
        SectorInfo("logistics", "sector.logistics"),
        SectorInfo("energy-utility", "sector.energy"),
        SectorInfo("hospitality", "sector.hospitality"),
        SectorInfo("education", "sector.education"),
        SectorInfo("construction", "sector.construction"),
        SectorInfo("cooperative", "sector.cooperative"),
    )

    var ledger: GeneralLedger = newLedger()
        private set

    var activeSectors: Set<String> = allSectors.map { it.id }.toSet()
        private set

    var lensMode: AppLensMode = AppLensMode.SIMPLE_GUIDED
    var localeCode: String = "en-US"
    var useDevanagariDigits: Boolean = false
    var groupingStyle: NumberGroupingStyle = NumberGroupingStyle.SOUTH_ASIAN_LAKH_CRORE
    var companyProfile: CompanyProfile = CompanyProfile()
    var isDemoLoaded: Boolean = false
        private set
    private val jsonCodec = Json { ignoreUnknownKeys = true; prettyPrint = false }

    private fun newLedger(): GeneralLedger = GeneralLedger("NPR").apply {
        registerAccounts(StandardNepalChartOfAccounts.ALL)
    }

    fun t(key: String, vararg args: Pair<String, String>): String =
        LocalizationRegistry.translate(localeCode, key, *args)

    fun formatMoney(money: Money): String = NumberFormatter.formatMoney(
        paisa = money.paisa,
        currency = money.currency,
        grouping = groupingStyle,
        useDevanagariDigits = useDevanagariDigits,
        useNepaliSymbol = localeCode == "ne-NP" || localeCode == "new-NP",
    )

    fun toggleSector(sectorId: String) {
        if (sectorId == "accounting-erp") return
        activeSectors = if (sectorId in activeSectors) activeSectors - sectorId else activeSectors + sectorId
    }

    fun recordSimpleMoneyIn(amount: Money, narration: String, isDigital: Boolean) {
        val acc = if (isDigital) "1002" else "1001"
        val idx = ledger.allEntries().size + 1
        ledger.post(
            JournalEntry(
                id = "SM-IN-$idx",
                voucherNumber = "RC-$idx",
                voucherType = VoucherType.RECEIPT,
                sectorId = "accounting-erp",
                bsDate = "2083-04-15",
                adDate = "2026-07-31",
                narration = narration,
                lines = listOf(
                    JournalLine(acc, debit = amount, narration = narration),
                    JournalLine("4001", credit = amount, narration = narration),
                ),
            )
        )
    }

    fun recordSimpleMoneyOut(amount: Money, narration: String, isDigital: Boolean) {
        val acc = if (isDigital) "1002" else "1001"
        val idx = ledger.allEntries().size + 1
        ledger.post(
            JournalEntry(
                id = "SM-OUT-$idx",
                voucherNumber = "PY-$idx",
                voucherType = VoucherType.PAYMENT,
                sectorId = "accounting-erp",
                bsDate = "2083-04-15",
                adDate = "2026-07-31",
                narration = narration,
                lines = listOf(
                    JournalLine("5200", debit = amount, narration = narration),
                    JournalLine(acc, credit = amount, narration = narration),
                ),
            )
        )
    }

    fun loadDemoBusinessNineSectors() {
        ledger = newLedger()
        // Opening Capital
        ledger.post(
            JournalEntry(
                id = "DEMO-CAP",
                voucherNumber = "JV-0001",
                voucherType = VoucherType.RECEIPT,
                sectorId = "accounting-erp",
                bsDate = "2083-04-01",
                adDate = "2026-07-17",
                narration = "Opening Owner Capital",
                lines = listOf(
                    JournalLine("1002", debit = Money.npr(2_500_000)),
                    JournalLine("3001", credit = Money.npr(2_500_000)),
                ),
            )
        )
        // Sector 1: Tax Invoice (QR Digital Discount) + Payroll SSF 31%
        val (invEntry, _) = accounting.postTaxInvoice(
            TaxInvoice(
                invoiceNo = "SI-2083-001",
                partyId = "CUST-KATHMANDU-01",
                partyPan = "601234567",
                bsDate = "2083-04-02",
                adDate = "2026-07-18",
                paymentMode = PaymentMode.QR_DIGITAL,
                lines = listOf(TaxInvoiceLine("ITEM-01", "Organic Tea Lot", 10, Money.npr(10_000), VatRate.STANDARD_13)),
            )
        )
        ledger.post(invEntry)
        val (_, payEntry) = accounting.postMonthlyPayroll(
            voucherNo = "PAY-2083-04",
            employeeId = "EMP-01",
            bsDate = "2083-04-30",
            adDate = "2026-08-15",
            input = NepalPayrollInput(Money.npr(100_000), Money.npr(50_000), isSsfEnrolled = true),
        )
        ledger.post(payEntry)

        // Sector 2: AgriTech Milk Collection
        val (_, agriEntry) = agriTech.recordMilkCollection(
            MilkCollectionRecord(
                receiptId = "MC-001",
                farmerId = "FARMER-KAVRE-1",
                bsDate = "2083-04-05",
                adDate = "2026-07-21",
                liters = FixedDecimal.fromLong(200),
                fatPercent = FixedDecimal.parse("4.5"),
                snfPercent = FixedDecimal.parse("8.5"),
                baseRatePerFatUnit = Money.npr(15),
                inputCreditDeduction = Money.npr(2_000),
            )
        )
        ledger.post(agriEntry)

        // Sector 3: Healthcare FEFO Encounter
        val (hcEntry, _) = healthcare.recordEncounterAndDispense(
            encounter = ClinicEncounter(
                encounterId = "ENC-001",
                patientId = "PAT-101",
                patientName = "Sita Sharma",
                bsDate = "2083-04-06",
                adDate = "2026-07-22",
                diagnosisIcd10 = "J06.9",
                consultationFee = Money.npr(800),
                insuranceCoveredAmount = Money.npr(500),
                dispensedDrugCode = "PARA-500",
                dispensedQty = 10L,
            ),
            batches = listOf(
                PharmacyBatch("B-1", "PARA-500", "Paracetamol 500mg", 100L, "2085-01-01", Money.npr(5), Money.npr(10))
            ),
            currentBsDate = "2083-04-06",
        )
        ledger.post(hcEntry)

        // Sector 4: Logistics Billty
        ledger.post(
            logistics.postConsignmentBillty(
                ConsignmentNoteBillty(
                    billtyNo = "BLT-001",
                    clientId = "CLIENT-BIRGUNJ",
                    vehicleNo = "BA 2 KHA 4455",
                    bsDate = "2083-04-08",
                    adDate = "2026-07-24",
                    freightCharge = Money.npr(45_000),
                    distanceKm = FixedDecimal.fromLong(270),
                    fuelLitersConsumed = FixedDecimal.fromLong(60),
                    expectedKmPerLiter = FixedDecimal.parse("4.5"),
                )
            )
        )

        // Sector 5: Energy & Utility (5% VAT >50 units)
        val (_, energyEntry) = energy.generateMeterBill("UTL-001", "CONS-POKHARA", "2083-04-10", "2026-07-26", 120L)
        ledger.post(energyEntry)

        // Sector 6: Hospitality Folio
        ledger.post(
            hospitality.settleGuestFolio(
                GuestFolio(
                    folioNo = "FOL-001",
                    guestId = "GUEST-ANNAPURNA",
                    timsPermitNo = "TIMS-2083-99",
                    roomChargesNpr = Money.npr(18_000),
                    fnbChargesNpr = Money.npr(6_000),
                    fnbRecipeCostNpr = Money.npr(1_800),
                    bsDate = "2083-04-12",
                    adDate = "2026-07-28",
                    isDigitalPayment = true,
                )
            )
        )

        // Sector 7: Education Fee Receipt
        ledger.post(
            education.postFeeReceipt(
                StudentFeeReceipt(
                    receiptNo = "EDU-001",
                    studentId = "STU-2083-07",
                    bsDate = "2083-04-14",
                    adDate = "2026-07-30",
                    grossTuitionFee = Money.npr(35_000),
                    scholarshipDiscount = Money.npr(5_000),
                    libraryLateFine = Money.npr(200),
                )
            )
        )

        // Sector 8: Construction IPC
        val (_, ipcEntry) = construction.generateIpc(
            ipcNo = "IPC-001",
            projectId = "PRJ-BRIDGE-01",
            clientId = "DOR-NEPAL",
            bsDate = "2083-04-16",
            adDate = "2026-08-01",
            measurements = listOf(
                MeasurementBookEntry(
                    itemCode = "BOQ-3.1",
                    description = "RCC M25 Concrete",
                    count = FixedDecimal.ONE,
                    lengthM = FixedDecimal.fromLong(10),
                    breadthM = FixedDecimal.fromLong(5),
                    heightM = FixedDecimal.parse("0.5"),
                    boqUnitRate = Money.npr(18_000),
                )
            ),
            mobilizationRecovery = Money.npr(20_000),
        )
        ledger.post(ipcEntry)

        // Sector 9: Cooperative Savings Collection
        ledger.post(
            cooperative.postMemberSavingsCollection(
                receiptNo = "COOP-001",
                memberId = "MEM-088",
                bsDate = "2083-04-18",
                adDate = "2026-08-03",
                depositAmount = Money.npr(25_000),
            )
        )

        isDemoLoaded = true
    }

    fun resetClean() {
        ledger = newLedger()
        isDemoLoaded = false
    }

    private fun bsToAdIso(bsDateStr: String): String {
        val parts = bsDateStr.trim().split("-")
        require(parts.size == 3) { "BS Date must be YYYY-MM-DD (e.g. 2083-04-15)" }
        val bs = BsDate(parts[0].toInt(), parts[1].toInt(), parts[2].toInt())
        return BikramSambatCalendar.bsToAd(bs).toString()
    }

    fun postDoubleEntryVoucher(
        voucherNo: String,
        voucherType: VoucherType,
        sectorId: String,
        bsDate: String,
        narration: String,
        lines: List<JournalLine>,
    ): JournalEntry {
        val adDate = bsToAdIso(bsDate)
        val entry = JournalEntry(
            id = "GL-${voucherNo.trim()}-${ledger.allEntries().size + 1}",
            voucherNumber = voucherNo.trim(),
            voucherType = voucherType,
            sectorId = sectorId,
            bsDate = bsDate.trim(),
            adDate = adDate,
            narration = narration.trim(),
            lines = lines,
        )
        ledger.post(entry)
        return entry
    }

    fun previewOrPostTaxInvoice(
        invoiceNo: String,
        partyId: String,
        partyPan: String?,
        bsDate: String,
        paymentMode: PaymentMode,
        vatRate: VatRate,
        quantity: Long,
        unitPriceMajor: String,
        currency: String,
        nrbRateStr: String,
        postToLedger: Boolean,
    ): Pair<VatCalculationResult, IrdCbmsPayload> {
        val adDate = bsToAdIso(bsDate)
        val unitPrice = Money.parse(unitPriceMajor, currency)
        val nrbRate = FixedDecimal.parse(nrbRateStr)
        val invoice = TaxInvoice(
            invoiceNo = invoiceNo.trim(),
            partyId = partyId.trim(),
            partyPan = partyPan?.trim()?.ifEmpty { null },
            bsDate = bsDate.trim(),
            adDate = adDate,
            paymentMode = paymentMode,
            lines = listOf(TaxInvoiceLine("ITEM-CUSTOM", "Billed Item/Service", quantity, unitPrice, vatRate)),
            currency = currency,
            nrbExchangeRateToNpr = nrbRate,
        )
        val (entry, cbms) = accounting.postTaxInvoice(invoice)
        if (postToLedger) {
            ledger.post(entry)
        }
        val subForeign = unitPrice * quantity
        val subNprPaisa = if (currency == "NPR") subForeign.paisa else subForeign.timesDecimal(nrbRate).paisa
        val vatCalc = TaxAndSectorMathEngine.calculateVat(Money(subNprPaisa, "NPR"), vatRate, invoice.isDigitalPayment)
        return vatCalc to cbms
    }

    fun previewOrPostPayroll(
        voucherNo: String,
        employeeId: String,
        bsDate: String,
        monthlyBasicMajor: String,
        monthlyAllowanceMajor: String,
        isSsfEnrolled: Boolean,
        isFemaleCredit: Boolean,
        annualLifeInsuranceMajor: String,
        annualHealthInsuranceMajor: String,
        annualChildTuitionMajor: String,
        postToLedger: Boolean,
    ): NepalPayrollTaxResult {
        val adDate = bsToAdIso(bsDate)
        val input = NepalPayrollInput(
            monthlyBasicSalary = Money.parse(monthlyBasicMajor, "NPR"),
            monthlyAllowances = Money.parse(monthlyAllowanceMajor, "NPR"),
            isSsfEnrolled = isSsfEnrolled,
            isFemaleRemunerationCreditEligible = isFemaleCredit,
            annualLifeInsurancePremium = Money.parse(annualLifeInsuranceMajor.ifBlank { "0" }, "NPR"),
            annualHealthInsurancePremium = Money.parse(annualHealthInsuranceMajor.ifBlank { "0" }, "NPR"),
            annualChildrenTuitionFee = Money.parse(annualChildTuitionMajor.ifBlank { "0" }, "NPR"),
        )
        val (res, entry) = accounting.postMonthlyPayroll(voucherNo.trim(), employeeId.trim(), bsDate.trim(), adDate, input)
        if (postToLedger) {
            ledger.post(entry)
        }
        return res
    }

    fun calculatePoolDepreciation(
        pool: NepalTaxDepreciationPool,
        openingWdvMajor: String,
        addShrawanPoushMajor: String,
        addMaghChaitraMajor: String,
        addBaisakhAshadhMajor: String,
        disposalProceedsMajor: String,
    ): NepalPoolDepreciationResult {
        val additions = mutableListOf<NepalPoolAddition>()
        Money.parse(addShrawanPoushMajor.ifBlank { "0" }).takeIf { it.isPositive() }?.let {
            additions += NepalPoolAddition(it, NepalAdditionTranche.SHRAWAN_TO_POUSH)
        }
        Money.parse(addMaghChaitraMajor.ifBlank { "0" }).takeIf { it.isPositive() }?.let {
            additions += NepalPoolAddition(it, NepalAdditionTranche.MAGH_TO_CHAITRA)
        }
        Money.parse(addBaisakhAshadhMajor.ifBlank { "0" }).takeIf { it.isPositive() }?.let {
            additions += NepalPoolAddition(it, NepalAdditionTranche.BAISAKH_TO_ASHADH)
        }
        return DepreciationAndFinancingEngine.nepalPoolDepreciation(
            pool = pool,
            openingWdv = Money.parse(openingWdvMajor.ifBlank { "0" }),
            additions = additions,
            disposalProceeds = Money.parse(disposalProceedsMajor.ifBlank { "0" }),
        )
    }

    fun calculateEmi(principalMajor: String, annualRatePctStr: String, tenureMonths: Int): EmiScheduleResult =
        DepreciationAndFinancingEngine.reducingBalanceEmiSchedule(
            principal = Money.parse(principalMajor),
            annualRatePercent = FixedDecimal.parse(annualRatePctStr),
            tenureMonths = tenureMonths,
        )

    fun postConstructionIpcAndEvm(
        ipcNo: String,
        projectId: String,
        clientId: String,
        bsDate: String,
        lengthM: String,
        breadthM: String,
        heightM: String,
        boqRateMajor: String,
        mobilizationRecoveryMajor: String,
        pvMajor: String,
        evMajor: String,
        acMajor: String,
        bacMajor: String,
        postToLedger: Boolean,
    ): Pair<np.com.sudip.sector.construction.InterimPaymentCertificate, EvmMetrics> {
        val adDate = bsToAdIso(bsDate)
        val mb = MeasurementBookEntry(
            itemCode = "BOQ-CUSTOM",
            description = "Measured Work",
            count = FixedDecimal.ONE,
            lengthM = FixedDecimal.parse(lengthM),
            breadthM = FixedDecimal.parse(breadthM),
            heightM = FixedDecimal.parse(heightM),
            boqUnitRate = Money.parse(boqRateMajor),
        )
        val (ipc, entry) = construction.generateIpc(
            ipcNo = ipcNo.trim(),
            projectId = projectId.trim(),
            clientId = clientId.trim(),
            bsDate = bsDate.trim(),
            adDate = adDate,
            measurements = listOf(mb),
            mobilizationRecovery = Money.parse(mobilizationRecoveryMajor.ifBlank { "0" }),
        )
        if (postToLedger) ledger.post(entry)
        val evm = construction.computeEvm(
            pv = Money.parse(pvMajor.ifBlank { "0" }),
            ev = Money.parse(evMajor.ifBlank { "0" }),
            ac = Money.parse(acMajor.ifBlank { "0" }),
            bac = Money.parse(bacMajor.ifBlank { "0" }),
        )
        return ipc to evm
    }

    fun calculateCustomsLandedCost(
        declarationNo: String,
        supplierId: String,
        bsDate: String,
        cifMajor: String,
        customsPct: String,
        excisePct: String,
        freightMajor: String,
        units: Long,
        postToLedger: Boolean,
    ): CustomsLandedCostResult {
        val adDate = bsToAdIso(bsDate)
        val (res, entry) = logistics.postCustomsImport(
            declarationNo = declarationNo.trim(),
            supplierId = supplierId.trim(),
            bsDate = bsDate.trim(),
            adDate = adDate,
            cifValue = Money.parse(cifMajor),
            customsRatePct = FixedDecimal.parse(customsPct),
            exciseRatePct = FixedDecimal.parse(excisePct),
            freightAndInsurance = Money.parse(freightMajor.ifBlank { "0" }),
            quantityUnits = units,
        )
        if (postToLedger) ledger.post(entry)
        return res
    }

    fun exportCsvReport(): String = ExportAndBiEngine.exportCsv(starSchema())
    fun exportTallyXmlReport(): String = ExportAndBiEngine.exportTallyXml(ledger.allEntries())

    fun exportEncryptedBackup(passphrase: String): String {
        require(passphrase.length >= 4) { "Passphrase must be at least 4 characters" }
        val payload = SudipBackupPayload(
            profile = companyProfile,
            entries = ledger.allEntries(),
            activeSectors = activeSectors,
        )
        val raw = jsonCodec.encodeToString(payload)
        val envelope = BackupArchiveEngine.encryptBackup(raw, passphrase)
        return jsonCodec.encodeToString(envelope)
    }

    fun importEncryptedBackup(envelopeJson: String, passphrase: String): Int {
        val envelope = jsonCodec.decodeFromString(BackupEnvelope.serializer(), envelopeJson)
        val plain = BackupArchiveEngine.decryptBackup(envelope, passphrase)
        val payload = jsonCodec.decodeFromString(SudipBackupPayload.serializer(), plain)
        val restoredLedger = newLedger()
        payload.entries.forEach { restoredLedger.post(it) }
        ledger = restoredLedger
        companyProfile = payload.profile
        activeSectors = payload.activeSectors + "accounting-erp"
        return payload.entries.size
    }

    fun importCsvVouchers(csvText: String): Int {
        val lines = csvText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        require(lines.size >= 2) { "CSV must have header and at least 1 row" }
        val grouped = linkedMapOf<String, MutableList<List<String>>>()
        for (row in lines.drop(1)) {
            val cols = row.split(",").map { it.trim() }
            if (cols.size < 10) continue
            grouped.getOrPut(cols[0]) { mutableListOf() }.add(cols)
        }
        var count = 0
        for ((entryId, rows) in grouped) {
            val first = rows.first()
            val jLines = rows.map { c ->
                val dr = Money(c[7].toLong(), c.getOrElse(10) { "NPR" })
                val cr = Money(c[8].toLong(), c.getOrElse(10) { "NPR" })
                JournalLine(accountId = c[6], debit = dr, credit = cr, narration = "Imported ${first[1]}")
            }
            val entry = JournalEntry(
                id = entryId,
                voucherNumber = first[1],
                voucherType = VoucherType.valueOf(first[2]),
                sectorId = first[3],
                bsDate = first[4],
                adDate = first[5],
                narration = "CSV Import ${first[1]}",
                lines = jLines,
            )
            ledger.post(entry)
            count++
        }
        return count
    }

    fun buildFormattedReportHtml(): String {
        val tb = trialBalance()
        val pnl = profitAndLoss()
        val bs = balanceSheet()
        val p = companyProfile
        val logoHtml = if (p.logoBase64.isNotBlank()) {
            """<img src="${p.logoBase64}" style="max-height:64px;max-width:140px;object-fit:contain;" />"""
        } else ""
        val tbRowsHtml = tb.rows.joinToString("") { r ->
            """<tr><td>${r.account.code}</td><td>${r.account.nameEn}</td><td class="num">${formatMoney(r.debitTotal)}</td><td class="num">${formatMoney(r.creditTotal)}</td></tr>"""
        }
        return """
            <!DOCTYPE html>
            <html><head><meta charset="UTF-8"><style>
              body{font-family:Georgia,serif;color:#1A1C1E;padding:28px;max-width:820px;margin:auto;}
              .hdr{display:flex;justify-content:space-between;align-items:center;border-bottom:3px solid #8B1E24;padding-bottom:12px;margin-bottom:16px;}
              h1{margin:0;color:#8B1E24;font-size:22px;} .sub{font-size:12px;color:#444;margin-top:4px;}
              h2{color:#0F2D52;font-size:15px;border-bottom:1px solid #CCC;padding-bottom:4px;margin-top:20px;}
              table{width:100%;border-collapse:collapse;font-size:12px;margin-top:8px;}
              th,td{border:1px solid #D5D8DC;padding:6px 8px;} th{background:#FAF7F2;color:#0F2D52;}
              .num{text-align:right;font-variant-numeric:tabular-nums;}
              .tot{font-weight:bold;background:#F4F6F9;}
              .sig{margin-top:42px;display:flex;justify-content:space-between;font-size:12px;}
              .ftr{margin-top:24px;font-size:11px;color:#666;text-align:center;border-top:1px dashed #CCC;padding-top:8px;}
            </style></head><body>
              <div class="hdr">
                <div>
                  <h1>${p.companyName}</h1>
                  <div class="sub">${p.address}${if (p.panVatNo.isNotBlank()) " | PAN/VAT: ${p.panVatNo}" else ""}${if (p.phone.isNotBlank()) " | Tel: ${p.phone}" else ""}</div>
                  <div class="sub">Fiscal Year: 2083/84 BS | Currency: ${ledger.currency}</div>
                </div>
                <div>$logoHtml</div>
              </div>
              <h2>1. NAS / NFRS Trial Balance</h2>
              <table>
                <tr><th>Code</th><th>Account Head</th><th class="num">Debit</th><th class="num">Credit</th></tr>
                $tbRowsHtml
                <tr class="tot"><td colspan="2">TOTAL (Balanced: ${tb.isBalanced})</td><td class="num">${formatMoney(tb.totalDebits)}</td><td class="num">${formatMoney(tb.totalCredits)}</td></tr>
              </table>
              <h2>2. Trading & Profit/Loss Summary</h2>
              <table>
                <tr><td>Total Operating & Other Income</td><td class="num">${formatMoney(pnl.totalIncome)}</td></tr>
                <tr><td>Total Expenses</td><td class="num">${formatMoney(pnl.totalExpense)}</td></tr>
                <tr class="tot"><td>Net Profit / (Loss)</td><td class="num">${formatMoney(pnl.netProfit)}</td></tr>
              </table>
              <h2>3. Balance Sheet Summary</h2>
              <table>
                <tr><td>Total Assets</td><td class="num">${formatMoney(bs.totalAssets)}</td></tr>
                <tr><td>Total Liabilities + Equity (incl. Net Profit)</td><td class="num">${formatMoney(bs.totalLiabilities + bs.totalEquityIncludingProfit)}</td></tr>
                <tr class="tot"><td>Accounting Equation Status</td><td class="num">${if (bs.isBalanced) "BALANCED (0 Paisa Drift)" else "UNBALANCED"}</td></tr>
              </table>
              <div class="sig">
                <div>Prepared By: SUDIP Offline Ledger</div>
                <div>Authorized Signatory: _______________________<br/><b>${p.signatoryName}</b></div>
              </div>
              <div class="ftr">${p.footerNote}</div>
            </body></html>
        """.trimIndent()
    }

    fun trialBalance(): TrialBalanceReport = ledger.trialBalance()
    fun profitAndLoss(): ProfitAndLossReport = ledger.profitAndLoss()
    fun balanceSheet(): BalanceSheetReport = ledger.balanceSheet()
    fun starSchema(): EnterpriseStarSchemaBundle = ExportAndBiEngine.buildStarSchema(ledger)

    fun runLocalAiAudit(): Triple<List<AuditAnomaly>, BenfordResult, CashFlowForecast> {
        val entries = ledger.allEntries()
        val dups = LocalAiAuditor.detectDuplicateVouchers(entries)
        val amounts = entries.map { it.totalDebit() }
        val benford = LocalAiAuditor.benfordFirstDigitTest(amounts)
        val cash = ledger.balanceSheet().assetLines.filterKeys { it == "1001" || it == "1002" }.values
            .fold(Money.ZERO_NPR) { acc, m -> acc + m }
        val forecast = LocalAiAuditor.forecastCashFlow(
            currentCash = cash,
            scheduledItems = listOf(
                ScheduledCashItem("AR-30", 15, Money.npr(50_000), isInflow = true),
                ScheduledCashItem("AP-30", 25, Money.npr(20_000), isInflow = false),
            ),
        )
        return Triple(dups, benford, forecast)
    }
}
