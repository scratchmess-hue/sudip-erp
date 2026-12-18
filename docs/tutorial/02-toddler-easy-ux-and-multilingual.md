# Tutorial 02: Toddler-Easy UX, BS↔AD Calendar & Multilingual Engine

## Dual-Lens Design
- **Simple / Guided Mode** removes accounting jargon (`Dr`/`Cr`/`Contra`) and presents 8 large (`56dp+`) color-coded action tiles in Nepali or English. Every transaction uses a 3-step visual wizard with a live preview of digital QR VAT discounts before posting.
- **Pro / Auditor Mode** exposes Material 3 Adaptive `NavigationRail`, Trial Balance, P&L, Balance Sheet, inbuilt offline SVG charts, 9-sector toggles, Deterministic Anomaly & Integrity Auditor, and Cryptographic Ledger Integrity verification.

## Exact BS 2000–2100 ↔ AD Calendar
`BikramSambatCalendar` anchors `BS 2000-01-01 == AD 1943-04-14` and stores an exact 101-year × 12-month day table (`36,889` days), verified by an exhaustive day-by-day round-trip test.

## Number & Language Formatting
`NumberFormatter.formatMoney` supports South Asian Lakh/Crore (`रु. १२,३४,५६७.८९`) and International Million/Billion (`NPR 1,234,567.89`), with zero-restart runtime switching across `en-US`, `ne-NP`, `hi-IN`, `new-NP`, and external JSON language packs.

## Android Live Screenshots (`v1.2.0`)
| Simple Mode (Nepali Khata) | Pro Mode (Double-Entry Voucher) |
| :---: | :---: |
| ![Simple Home](images/01_nepali_khata_simple.png) | ![Pro Voucher Entry](images/02_pro_voucher_entry.png) |
