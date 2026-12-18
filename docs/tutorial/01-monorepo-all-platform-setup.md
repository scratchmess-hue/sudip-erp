# Tutorial 01: Monorepo & All-Platform Setup

SUDIP uses a single Kotlin Multiplatform (`2.5.0`) + Compose Multiplatform (`1.13.0`) Gradle monorepo targeting 6 platforms: Android, iOS, Windows, macOS, Linux, and Web/PWA (Kotlin/Wasm + JS fallback).

## Module Map
- `:core:math-engine` — Exact integer-paisa `Money`, `FixedDecimal` (`BigInt`), General Ledger, Depreciation, EMI, Tax, and Sector formulas.
- `:core:i18n-calendar` — Bidirectional BS 2000–2100 ↔ AD calendar, Devanagari digits, Lakh/Crore grouping, and runtime language packs.
- `:core:database` — SQLDelight `2.4.1` schema with SQLCipher (Android/iOS/Desktop) and WebCrypto/OPFS (Web), SHA-256 hash-chained audit log, and `.sudipbackup`.
- `:core:local-ai` — 100% offline Benford's Law, duplicate voucher, ITC mismatch, and 30/60/90-day cash-flow forecasting.
- `:core:export-bi` — A4 PDF, OOXML `.xlsx` with `=SUM` formulas, Tally `.xml`, CA Audit Binder `.zip`, Star Schema for Microsoft Fabric & Google Looker.
- `:sudip-plugin-api` & `:extensions:samples` — Modular permission-scoped extension SDK with 3 working sample plugins.
- `:sector:*` — All 9 unified sector modules posting balanced `JournalEntry` records into the shared ledger.
- `:core:ui` — Shared Dual-Lens Compose UI (`Simple / Guided Mode` ↔ `Pro / Auditor Mode`).
- `:app-android`, `:app-ios`, `:app-desktop`, `:app-web` — Platform entrypoints and native packaging.
