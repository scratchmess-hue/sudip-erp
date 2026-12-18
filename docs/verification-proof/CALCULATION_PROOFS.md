# SUDIP Worked Mathematical & Statutory Calculation Proofs

All calculations below are executed using exact integer minor units (`Money` in paisa, `1/100` NPR) and `FixedDecimal` (`BigInt` base-$10^9$ arithmetic) with `RoundingMode.HALF_UP`. Zero `Float` or `Double` is used.

---

## Proof A: Nepal VAT (13% / 5%) + 10% Digital Payment Discount + Credit Note + Forex

1. **Standard 13% VAT Invoice (Cash):**
   - Taxable Amount: `NPR 100,000.00` (`10,000,000` paisa)
   - Gross VAT (`13%`): `NPR 13,000.00`
   - Digital Discount: `NPR 0.00`
   - Total Invoice: `NPR 113,000.00`
2. **QR / Digital Payment 13% VAT Invoice:**
   - Taxable Amount: `NPR 100,000.00`
   - Gross VAT (`13%`): `NPR 13,000.00`
   - Digital Payment VAT Discount (`10% of VAT`): `NPR 1,300.00`
   - Net VAT Payable: `NPR 11,700.00`
   - Total Invoice: `NPR 111,700.00`
3. **Special 5% VAT Utility Invoice:**
   - Taxable Amount: `NPR 10,000.00` -> Net VAT (`5%`) = `NPR 500.00` -> Total = `NPR 10,500.00`
4. **Linked Credit Note:**
   - Return Taxable `NPR 10,000.00` + VAT `NPR 1,170.00` -> Dr `4001 Sales 10,000.00`, Dr `2100 VAT Payable 1,170.00`, Cr `1100 AR 11,170.00`.
5. **Multi-Currency USD Export Settlement:**
   - Export `USD 1,000.00` booked at NRB rate `133.50` = `NPR 133,500.00`
   - Settled at NRB rate `135.00` = `NPR 135,000.00`
   - **Realized Forex Gain:** `NPR 1,500.00` (Cr `4020 Forex Realized Gain`)

---

## Proof B: FY 2083/84 Payroll + SSF 31% + Tax Credits

Given: `Monthly Basic = NPR 100,000.00`, `Monthly Allowances = NPR 50,000.00` (`Annual Gross = NPR 1,800,000.00`).

### Case (i): SSF-Enrolled Male Employee
- SSF Employee (`11%` of Basic `1,200,000`): `NPR 132,000.00`
- SSF Employer (`20%` of Basic `1,200,000`): `NPR 240,000.00`
- Total SSF (`31%`): `NPR 372,000.00`
- Retirement Fund Deduction: `min(1/3 * 1,800,000 = 600,000, 500,000, 132,000)` = `NPR 132,000.00`
- Taxable Income: `1,800,000 - 132,000` = `NPR 1,668,000.00`
- Tax Slabs:
  - `0 – 1,000,000`: `0%` (`1%` SST waived for SSF) = `NPR 0.00`
  - `1,000,000 – 1,500,000` (`500,000` @ `10%`) = `NPR 50,000.00`
  - `1,500,000 – 1,668,000` (`168,000` @ `20%`) = `NPR 33,600.00`
- **Net Annual Tax:** **`NPR 83,600.00`**

### Case (ii): Non-SSF Employee
- Taxable Income: `NPR 1,800,000.00`
- Slabs: `10,000.00` (`1%` SST on 10L) + `50,000.00` (`10%` on 5L) + `60,000.00` (`20%` on 3L) = **`NPR 120,000.00`**

### Case (iii): SSF-Enrolled Female Remuneration Tax Credit (`10%`)
- Gross Tax: `NPR 83,600.00`
- `10%` Female Tax Credit: `NPR 8,360.00`
- **Net Annual Tax:** **`NPR 75,240.00`**

---

## Proof C: Nepal Pool-B Depreciation, Reducing-Balance EMI, Cooperative NPA & Construction EVM

1. **Pool-B (`25%`) WDV Depreciation:**
   - Opening WDV: `NPR 400,000.00`
   - Additions: Shrawan–Poush `120,000 * 3/3 = 120,000`; Magh–Chaitra `90,000 * 2/3 = 60,000` (`30,000` unabsorbed); Baisakh–Ashadh `60,000 * 1/3 = 20,000` (`40,000` unabsorbed).
   - Total Absorbed Additions: `NPR 200,000.00`; Unabsorbed carried to next year: `NPR 70,000.00`
   - Disposal Proceeds: `NPR 20,000.00`
   - Depreciation Base: `400,000 + 200,000 - 20,000` = `NPR 580,000.00`
   - **Depreciation Expense (`25%`):** `NPR 145,000.00`
   - **Closing WDV Carried Forward:** `(580,000 - 145,000) + 70,000` = `NPR 505,000.00`
2. **Reducing-Balance Loan EMI (`NPR 1,000,000.00` @ `12%` p.a., `12` months):**
   - Monthly Rate $r = 0.12 / 12 = 0.01$
   - Monthly EMI: `NPR 88,848.79`
   - Total Principal Repaid across 12 installments: **`NPR 1,000,000.00`** (`0` paisa drift; closing balance = `0.00`).
3. **Cooperative NPA Provisioning:**
   - Delinquent 1–12m (`NPR 200,000.00` @ `35%`) + Delinquent >12m (`NPR 50,000.00` @ `100%`) = **`NPR 120,000.00`**
4. **Construction EVM (`PV=500,000`, `EV=450,000`, `AC=480,000`, `BAC=1,000,000`):**
   - `CV = -30,000.00`, `SV = -50,000.00`, `CPI = 0.9375`, `SPI = 0.9000`.

---

## Proof D: Unified 9-Sector Consolidation & BI Reconciliation
Executed in `SudipConsolidationAndUiTest.proofDNineSectorConsolidationAndBiReconciliation`:
- Posts realistic transactions across all 9 sectors (Accounting/VAT/Payroll, AgriTech, Healthcare FEFO, Logistics, Energy/Utility 5% VAT, Hospitality, Education, Construction IPC, Cooperative Savings).
- Verifies `TrialBalanceReport.isBalanced == true`, `BalanceSheetReport.isBalanced == true`, and `EnterpriseStarSchemaBundle.totalFactDebitPaisa == totalFactCreditPaisa == TrialBalance.totalDebits.paisa` (`0` paisa drift).
