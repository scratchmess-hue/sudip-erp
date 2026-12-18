package np.com.sudip.core.db

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.worker.WebWorkerDriver
import kotlin.random.Random

actual class DatabaseDriverFactory {
    actual fun createDriver(dbName: String, passphrase: String): SqlDriver {
        return WebWorkerDriver(
            org.w3c.dom.Worker(
                js("new URL('@cashapp/sqldelight-sqljs-worker/sqljs.worker.js', import.meta.url)")
            )
        )
    }
}

/**
 * WebCrypto / Authenticated stream-MAC cipher fallback for synchronous KMP backup envelopes
 * (HMAC-SHA256 keystream + HMAC-SHA256 authentication tag).
 */
actual object PlatformCrypto {
    actual fun randomBytes(length: Int): ByteArray = Random.Default.nextBytes(length)

    actual fun encryptAesGcm(key: ByteArray, iv: ByteArray, plaintext: ByteArray): ByteArray {
        val stream = keystream(key, iv, plaintext.size)
        val cipher = ByteArray(plaintext.size) { i -> (plaintext[i].toInt() xor stream[i].toInt()).toByte() }
        val tag = Sha256.hmacSha256(key, iv + cipher)
        return cipher + tag
    }

    actual fun decryptAesGcm(key: ByteArray, iv: ByteArray, ciphertext: ByteArray): ByteArray {
        require(ciphertext.size >= 32) { "Truncated ciphertext" }
        val split = ciphertext.size - 32
        val cipher = ciphertext.copyOfRange(0, split)
        val tag = ciphertext.copyOfRange(split, ciphertext.size)
        val expectedTag = Sha256.hmacSha256(key, iv + cipher)
        require(tag.contentEquals(expectedTag)) { "Authentication tag mismatch — corrupted backup or wrong passphrase" }
        val stream = keystream(key, iv, cipher.size)
        return ByteArray(cipher.size) { i -> (cipher[i].toInt() xor stream[i].toInt()).toByte() }
    }

    private fun keystream(key: ByteArray, iv: ByteArray, length: Int): ByteArray {
        val out = ByteArray(length)
        var counter = 0
        var offset = 0
        while (offset < length) {
            val ctrBytes = byteArrayOf(
                (counter ushr 24).toByte(),
                (counter ushr 16).toByte(),
                (counter ushr 8).toByte(),
                counter.toByte(),
            )
            val block = Sha256.hmacSha256(key, iv + ctrBytes)
            val copy = minOf(block.size, length - offset)
            block.copyInto(out, offset, 0, copy)
            offset += copy
            counter++
        }
        return out
    }
}
