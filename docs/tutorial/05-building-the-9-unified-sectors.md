# Tutorial 05: Building the 9 Unified Sectors on One General Ledger

Every sector implements `SectorModuleProvider` (`:sudip-plugin-api`) and posts balanced `JournalEntry` records into the shared `GeneralLedger`:

1. **Accounting & ERP (`:sector:accounting-erp`):** Vouchers, CoA, NRB Forex, FIFO/Weighted-Avg/FEFO inventory, VAT + CBMS, FY 2083/84 Payroll.
2. **AgriTech (`:sector:agritech`):** Fat/SNF milk pricing, input credit recovery, patronage dividends.
3. **Healthcare (`:sector:healthcare`):** Mandatory FEFO pharmacy dispensing, expiry blocking, HL7 FHIR JSON bundles.
4. **Logistics (`:sector:logistics`):** Billty consignment notes, `km/L` fuel anomaly detection, HS-code Customs Landed Cost.
5. **Energy & Utility (`:sector:energy-utility`):** Tiered kWh billing with `5%` VAT >50 units, Technical & Commercial Loss %.
6. **Hospitality (`:sector:hospitality`):** Guest folios with TIMS permits, kitchen recipe BoM COGS, ADR/Occupancy/RevPAR.
7. **Education (`:sector:education`):** NEB/SEE 4.0 GPA calculator, fee receipts with scholarships & library fines.
8. **Construction (`:sector:construction`):** DoR/DUDBC Measurement Book (`L × B × H`), IPCs (retention, mobilization recovery, TDS, VAT), and EVM (`CPI`, `SPI`, `EAC`).
9. **Cooperative (`:sector:cooperative`):** Reducing-balance EMI, COPOMIS `application/vnd.api+json`, NCRA/2081 caps (`1M/2.5M/5M NPR`, `15%` dividend, CIB >1M), NPA provisioning, and 15 NEFSCUN PEARLS ratios.

## Consolidated Accountant Trial Balance, Charts & Balance Sheet on Android
![Trial Balance, Charts & Balance Sheet](images/05_inbuilt_charts_reports.png)
