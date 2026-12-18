# Tutorial 03: Zero-Defect Accounting & Exact Fixed-Point Math Engine

## Why No `Float` or `Double`?
IEEE-754 binary floating-point cannot represent `0.10` or `0.01` exactly. In SUDIP, `Money` stores signed integer minor units (`paisa: Long`, 1/100th base unit) with overflow-checked `safeAdd`, `safeSubtract`, `safeMultiply`, and `allocateProRata` (guaranteed `0` paisa drift).

For percentages, tax rates, EMI compounding `(1+r)^n`, and financial ratios, `FixedDecimal` uses a pure-KMP arbitrary-precision `BigInt` (base $10^9$ limbs) with explicit `scale` and `RoundingMode.HALF_UP` / `HALF_EVEN`.

## Double-Entry Invariant
Every `JournalEntry` enforces `sum(Dr) == sum(Cr)` in its `init` block before it can even be constructed, and `GeneralLedger.balanceSheet()` enforces `Assets == Liabilities + Equity (including Net Profit)`.

## Live Android Accountant Workbench Screenshots
| Double-Entry Voucher Entry | Reducing-Balance Loan EMI | NAS / NFRS Trial Balance & Balance Sheet |
| :---: | :---: | :---: |
| ![Voucher Entry](images/02_pro_voucher_entry.png) | ![Loan EMI](images/05_calc_emi_schedule.png) | ![Trial Balance](images/06_reports_trial_balance_bs.png) |
