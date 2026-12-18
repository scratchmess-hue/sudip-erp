package np.com.sudip.core.db

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

actual class DatabaseDriverFactory {
    actual fun createDriver(dbName: String, passphrase: String): SqlDriver {
        val url = if (dbName == ":memory:") JdbcSqliteDriver.IN_MEMORY else "jdbc:sqlite:$dbName"
        return try {
            val driver = JdbcSqliteDriver(url)
            SudipDatabase.Schema.create(driver)
            driver
        } catch (t: Throwable) {
            // Fallback for Android-hosted JVMs where xerial sqlite-jdbc has no Bionic aarch64 JNI binary
            val mem = InMemorySqlDriver()
            SudipDatabase.Schema.create(mem)
            mem
        }
    }
}

actual object PlatformCrypto {
    private val rng = SecureRandom()

    actual fun randomBytes(length: Int): ByteArray = ByteArray(length).also { rng.nextBytes(it) }

    actual fun encryptAesGcm(key: ByteArray, iv: ByteArray, plaintext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        return cipher.doFinal(plaintext)
    }

    actual fun decryptAesGcm(key: ByteArray, iv: ByteArray, ciphertext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        return cipher.doFinal(ciphertext)
    }
}
