# SUDIP (सुदीप) — Smart Unified Digital Integrated Platform

**One-Stop, All-Platform, Offline-First Unified Economic & 9-Sector ERP**
*(Android, iOS, Windows, macOS, Linux & Web/PWA — Apache-2.0, Zero Ads, Zero Tracking, Zero Floating-Point Currency)*

---

## Architecture Overview

```mermaid
flowchart TB
    UI[":core:ui — Dual-Lens Compose Multiplatform UI<br/>(Simple Guided Mode ↔ Pro / Auditor Mode)"]
    Apps["6 Platform Targets<br/>:app-android | :app-ios | :app-desktop | :app-web (Wasm/JS PWA)"]
    Sectors["9 Unified Sector Modules<br/>1. Accounting & ERP | 2. AgriTech | 3. Healthcare<br/>4. Logistics & Customs | 5. Energy & Utility | 6. Hospitality<br/>7. Education | 8. Construction BOQ | 9. Cooperative & Microfinance"]
    Core["Core Engines<br/>:core:math-engine (Exact Paisa & BigInt FixedDecimal)<br/>:core:i18n-calendar (BS 2000–2100 ↔ AD, ne-NP/en-US/hi-IN/new-NP)<br/>:core:database (SQLDelight + SQLCipher/WebCrypto + SHA-256 Audit Chain)<br/>:core:local-ai (Benford's Law, Anomalies, 30/60/90d Cash Forecast)<br/>:core:export-bi (PDF, XLSX, Tally XML, .sudipbackup, Fabric & Looker)"]
    Plugin[":sudip-plugin-api + :extensions:samples<br/>(GST Tax, Bluetooth Scale/ESC-POS, Webhook ERP Sync)"]

    Apps --> UI
    UI --> Sectors
    Sectors --> Core
    Plugin --> Core
```

---

## Dual-Lens Experience
1. **Simple / Guided Mode (Default):** Zero accounting jargon. High-contrast `56dp+` action tiles (**Money In / पैसा आयो**, **Money Out / पैसा गयो**, **Make Bill / बिल बनाउनुहोस्**, **Who Owes Me / उधारो लिने**, **Who I Owe / तिर्न बाँकी**, **My Stock / स्टक**, **My Staff / कर्मचारी**, **Business Health / व्यापार अवस्था**), 3-step visual wizards, traffic-light gauges, and a 1-tap **Try Demo Business** sandbox.
2. **Pro / Auditor Mode:** Material 3 Adaptive workspace (`NavigationRail` + multi-pane grids), Trial Balance, NAS/NFRS Balance Sheet, Trading & P&L, 9-Sector toggle hub, 100% offline Local AI Auditor, **Verify Ledger Integrity**, and one-click **CA Audit Binder ZIP**.

### Real Android Device Showcase (`SUDIP-v1.1.1.apk` on Android 15)

| Simple Mode (Home) | Pro: Double-Entry Voucher | Pro: VAT + 10% QR + CBMS | Pro: FY 2083/84 Payroll + SSF |
| :---: | :---: | :---: | :---: |
| ![Simple Mode Home](docs/tutorial/images/01_simple_mode_home.png) | ![Pro Voucher Entry](docs/tutorial/images/02_pro_voucher_entry.png) | ![VAT & CBMS](docs/tutorial/images/03_calc_vat_cbms.png) | ![Payroll SSF 31%](docs/tutorial/images/04_calc_payroll_ssf31.png) |

| Pro: Reducing-Balance EMI | Pro: Trial Balance & Balance Sheet | Pro: Offline AI & CSV Export |
| :---: | :---: | :---: |
| ![Loan EMI Schedule](docs/tutorial/images/05_calc_emi_schedule.png) | ![Trial Balance & BS](docs/tutorial/images/06_reports_trial_balance_bs.png) | ![AI Audit & Export](docs/tutorial/images/07_ai_audit_and_export.png) |

---

## 1-Command Run & Build Guides

| Platform | Command | Output |
| :--- | :--- | :--- |
| **Desktop (Windows/macOS/Linux)** | `./gradlew :app-desktop:run` / `:app-desktop:packageDistributionForCurrentOS` | `.msi`/`.exe`, `.dmg`/`.pkg`, `.deb`/`.rpm`/`.AppImage` |
| **Web / PWA (Kotlin/Wasm + JS)** | `./gradlew :app-web:wasmJsBrowserDistribution` | Offline PWA (`index.html`, `sw.js`, `.wasm`) |
| **Android (API 26–36)** | `./gradlew :app-android:assembleRelease :app-android:bundleRelease` | Signed `.apk` & `.aab` |
| **iOS & iPadOS (15+)** | `./gradlew :app-ios:linkDebugFrameworkIosSimulatorArm64` | `SudipKit.framework` / XCFramework |
| **All Verification Gates** | `./gradlew verifyZeroAdsAndTrackers verifyFinancialPrecisionAndZeroPlaceholders detekt jvmTest` | Zero-Ad, Zero-Float, Detekt, Unit/Property/UI Tests |

---

## Tutorial Series
1. [01 — Monorepo & All-Platform Setup](docs/tutorial/01-monorepo-all-platform-setup.md)
2. [02 — Toddler-Easy UX, BS↔AD Calendar & Multilingual Engine](docs/tutorial/02-toddler-easy-ux-and-multilingual.md)
3. [03 — Zero-Defect Accounting & Exact Fixed-Point Math Engine](docs/tutorial/03-zero-defect-accounting-and-math-engine.md)
4. [04 — Nepal Tax (VAT, CBMS), FY 2083/84 Payroll & SSF 31%](docs/tutorial/04-nepal-tax-cbms-payroll-and-ssf.md)
5. [05 — Building the 9 Unified Sectors on One General Ledger](docs/tutorial/05-building-the-9-unified-sectors.md)
6. [06 — Encrypted Storage, Hash-Chained Audit Trail & Store Readiness](docs/tutorial/06-encrypted-storage-audit-trail-and-store-readiness.md)
7. [07 — Microsoft Fabric & Google Looker / Looker Studio Analytics](docs/tutorial/07-microsoft-fabric-and-looker-analytics.md)
8. [08 — Creating Custom Kotlin Extensions with `:sudip-plugin-api`](docs/tutorial/08-creating-custom-kotlin-extensions.md)

## Verification & Mathematical Proofs
- [Execution & Audit Report](docs/verification-proof/EXECUTION_AND_AUDIT_REPORT.md)
- [Worked Calculation Proofs (Proofs A–D)](docs/verification-proof/CALCULATION_PROOFS.md)
