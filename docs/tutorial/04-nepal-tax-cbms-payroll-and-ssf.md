# Tutorial 04: Nepal Tax (VAT, CBMS), FY 2083/84 Payroll & SSF 31%

## Multi-Rate VAT & Digital Payment VAT Discount
`TaxAndSectorMathEngine.calculateVat` supports:
- `13%` Standard VAT, `5%` Special Rate (e.g., electricity >50 units), `0%` Zero-Rated Export, and `Exempt`.
- **10% Digital-Payment VAT Discount:** For `QR_DIGITAL`, `CARD`, `WALLET`, or `MOBILE_BANKING` payments, `10%` of the VAT is discounted at billing and tracked in `IrdCbmsPayload.digitalVatDiscountNpr`.
- **Immutable Tax Invoices:** Posted invoices cannot be edited; corrections are posted via `postCreditNote(...)`.

## FY 2083/84 Unified Salary Tax & SSF 31%
- **SSF 31%:** `11%` employee + `20%` employer on basic salary.
- **Deductions:** Retirement fund (`min(1/3 gross, 5,00,000, actual)`), Children education (`min(25% tuition, 25,000)`), Life (`<= 40,000`), Health (`<= 20,000`).
- **Slabs:** `0–10L: 1%` (waived for SSF/pension/sole-proprietor), `10–15L: 10%`, `15–25L: 20%`, `25–40L: 27%`, `>40L: 29%`, plus `10%` Female Remuneration Tax Credit.

## Live Android Tax & Payroll Screenshots
| Nepal VAT + 10% QR Discount + CBMS | FY 2083/84 Payroll & SSF 31% |
| :---: | :---: |
| ![VAT & CBMS](images/03_calc_vat_cbms.png) | ![Payroll SSF 31%](images/04_calc_payroll_ssf31.png) |
