# Google Play Data Safety Declaration — SUDIP

- **Does this app collect or share any user data?** No.
- **Is all data encrypted in transit?** Yes (strict TLS 1.3 `network_security_config.xml`, cleartext disabled).
- **Is local data encrypted?** Yes (SQLCipher AES-256 with Android Keystore / StrongBox key wrapping, `android:allowBackup="false"`).
- **Third-party ad or analytics SDKs:** None (enforced by `verifyZeroAdsAndTrackers` Gradle gate).
