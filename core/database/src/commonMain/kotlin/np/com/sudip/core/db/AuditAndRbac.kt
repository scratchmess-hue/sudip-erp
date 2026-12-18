package np.com.sudip.core.db

import app.cash.sqldelight.db.SqlDriver
import kotlinx.serialization.Serializable

@Serializable
enum class UserRole(val permissions: Set<String>) {
    OWNER(setOf("ALL")),
    ACCOUNTANT(setOf("POST_VOUCHER", "VIEW_LEDGER", "EXPORT_BI", "MANAGE_INVENTORY", "MANAGE_PAYROLL")),
    AUDITOR(setOf("VIEW_LEDGER", "VERIFY_AUDIT", "EXPORT_BINDER")),
    CASHIER(setOf("POST_RECEIPT", "POST_PAYMENT", "CREATE_BILL", "VIEW_POS")),
    SECTOR_STAFF(setOf("POST_SECTOR_EVENT", "VIEW_SECTOR")),
    VIEWER(setOf("VIEW_DASHBOARD")),
}

@Serializable
data class AuditVerificationResult(
    val isValid: Boolean,
    val totalEntries: Int,
    val firstCorruptedSeqNo: Long? = null,
    val reason: String? = null,
)

@Serializable
data class BackupEnvelope(
    val formatVersion: Int = 1,
    val saltHex: String,
    val ivHex: String,
    val cipherTextHex: String,
    val payloadSha256: String,
)

expect class DatabaseDriverFactory {
    fun createDriver(dbName: String = "sudip.db", passphrase: String = ""): SqlDriver
}

expect object PlatformCrypto {
    fun randomBytes(length: Int): ByteArray
    fun encryptAesGcm(key: ByteArray, iv: ByteArray, plaintext: ByteArray): ByteArray
    fun decryptAesGcm(key: ByteArray, iv: ByteArray, ciphertext: ByteArray): ByteArray
}

object AuditTrailService {
    const val GENESIS_HASH = "0000000000000000000000000000000000000000000000000000000000000000"

    fun computeEntryHash(
        seqNo: Long,
        timestampUtc: String,
        bsDate: String,
        userId: String,
        role: String,
        sectorId: String,
        entityType: String,
        entityId: String,
        action: String,
        payloadJson: String,
        prevHash: String,
    ): String {
        val canonical = "$seqNo|$timestampUtc|$bsDate|$userId|$role|$sectorId|$entityType|$entityId|$action|$payloadJson|$prevHash"
        return Sha256.sha256Hex(canonical)
    }

    fun appendEvent(
        db: SudipDatabase,
        timestampUtc: String,
        bsDate: String,
        userId: String,
        role: UserRole,
        sectorId: String,
        entityType: String,
        entityId: String,
        action: String,
        payloadJson: String,
    ): String {
        val queries = db.sudipDatabaseQueries
        val last = queries.selectLastAuditLog().executeAsOneOrNull()
        val nextSeq = (last?.seq_no ?: 0L) + 1L
        val prevHash = last?.entry_hash ?: GENESIS_HASH
        val entryHash = computeEntryHash(
            seqNo = nextSeq,
            timestampUtc = timestampUtc,
            bsDate = bsDate,
            userId = userId,
            role = role.name,
            sectorId = sectorId,
            entityType = entityType,
            entityId = entityId,
            action = action,
            payloadJson = payloadJson,
            prevHash = prevHash,
        )
        queries.insertAuditLog(
            timestamp_utc = timestampUtc,
            bs_date = bsDate,
            user_id = userId,
            role = role.name,
            sector_id = sectorId,
            entity_type = entityType,
            entity_id = entityId,
            action = action,
            payload_json = payloadJson,
            prev_hash = prevHash,
            entry_hash = entryHash,
        )
        return entryHash
    }

    fun verifyIntegrity(db: SudipDatabase): AuditVerificationResult {
        val rows = db.sudipDatabaseQueries.selectAllAuditLogs().executeAsList()
        var expectedPrev = GENESIS_HASH
        for (row in rows) {
            if (row.prev_hash != expectedPrev) {
                return AuditVerificationResult(
                    isValid = false,
                    totalEntries = rows.size,
                    firstCorruptedSeqNo = row.seq_no,
                    reason = "prev_hash mismatch at seq_no=${row.seq_no}",
                )
            }
            val recomputed = computeEntryHash(
                seqNo = row.seq_no,
                timestampUtc = row.timestamp_utc,
                bsDate = row.bs_date,
                userId = row.user_id,
                role = row.role,
                sectorId = row.sector_id,
                entityType = row.entity_type,
                entityId = row.entity_id,
                action = row.action,
                payloadJson = row.payload_json,
                prevHash = row.prev_hash,
            )
            if (recomputed != row.entry_hash) {
                return AuditVerificationResult(
                    isValid = false,
                    totalEntries = rows.size,
                    firstCorruptedSeqNo = row.seq_no,
                    reason = "SHA-256 tamper detected at seq_no=${row.seq_no}",
                )
            }
            expectedPrev = row.entry_hash
        }
        return AuditVerificationResult(
            isValid = true,
            totalEntries = rows.size,
        )
    }
}

object BackupArchiveEngine {
    fun encryptBackup(plaintextJson: String, passphrase: String): BackupEnvelope {
        val salt = PlatformCrypto.randomBytes(16)
        val iv = PlatformCrypto.randomBytes(12)
        val key = Sha256.pbkdf2HmacSha256(passphrase, salt, iterations = 10_000, keyLengthBytes = 32)
        val plaintextBytes = plaintextJson.encodeToByteArray()
        val payloadHash = Sha256.sha256Hex(plaintextJson)
        val cipherBytes = PlatformCrypto.encryptAesGcm(key, iv, plaintextBytes)
        return BackupEnvelope(
            saltHex = salt.toHex(),
            ivHex = iv.toHex(),
            cipherTextHex = cipherBytes.toHex(),
            payloadSha256 = payloadHash,
        )
    }

    fun decryptBackup(envelope: BackupEnvelope, passphrase: String): String {
        val salt = envelope.saltHex.hexToBytes()
        val iv = envelope.ivHex.hexToBytes()
        val cipher = envelope.cipherTextHex.hexToBytes()
        val key = Sha256.pbkdf2HmacSha256(passphrase, salt, iterations = 10_000, keyLengthBytes = 32)
        val plainBytes = PlatformCrypto.decryptAesGcm(key, iv, cipher)
        val plainText = plainBytes.decodeToString()
        val actualHash = Sha256.sha256Hex(plainText)
        require(actualHash == envelope.payloadSha256) {
            "Backup SHA-256 manifest verification failed — atomic rollback triggered"
        }
        return plainText
    }

    private fun ByteArray.toHex(): String =
        joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }

    private fun String.hexToBytes(): ByteArray {
        require(length % 2 == 0) { "Invalid hex length" }
        return ByteArray(length / 2) { i ->
            substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }
}
