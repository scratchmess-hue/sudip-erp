# Tutorial 06: Encrypted Storage, Hash-Chained Audit Trail & Store Readiness

## Encrypted Storage Across All 6 Targets
- **Android:** SQLCipher AES-256 (`net.zetetic:sqlcipher-android`) + Keystore/StrongBox, `android:allowBackup="false"`, `FLAG_SECURE`, TLS 1.3 `network_security_config.xml`.
- **iOS:** SQLCipher + Apple Keychain + `APP_STORE_PRIVACY_MANIFEST.xcprivacy` (`NSPrivacyTracking = false`).
- **Desktop:** SQLite/SQLCipher + OS Keychain + PBKDF2-HMAC-SHA256.
- **Web/PWA:** WebWorkerDriver (OPFS/IndexedDB) + WebCrypto/HMAC-authenticated encryption + Service Worker (`sw.js`).

## Cryptographic Hash-Chained Audit Log
`AuditTrailService` chains every state mutation with `entry_hash = SHA-256(seq_no|timestamp_utc|bs_date|user_id|role|sector_id|entity_type|entity_id|action|payload_json|prev_hash)`. Even a 1-byte database modification is immediately flagged by `verifyIntegrity()`.

## Live Android Integrity, Offline AI Audit & CSV Export
![Offline AI & SHA-256 Audit](images/07_ai_audit_and_export.png)
