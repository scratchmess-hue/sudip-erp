package np.com.sudip.core.db

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DatabaseAuditAndBackupTest {

    @Test
    fun auditChainDetectsOneByteTamper() {
        val driver = DatabaseDriverFactory().createDriver(":memory:")
        val db = SudipDatabase(driver)

        AuditTrailService.appendEvent(
            db = db,
            timestampUtc = "2026-07-17T08:00:00Z",
            bsDate = "2083-04-01",
            userId = "u-owner",
            role = UserRole.OWNER,
            sectorId = "accounting-erp",
            entityType = "JournalEntry",
            entityId = "JV-001",
            action = "POST",
            payloadJson = """{"amount":100000}""",
        )
        AuditTrailService.appendEvent(
            db = db,
            timestampUtc = "2026-07-17T09:00:00Z",
            bsDate = "2083-04-01",
            userId = "u-ca",
            role = UserRole.ACCOUNTANT,
            sectorId = "agritech",
            entityType = "MilkCollection",
            entityId = "MC-001",
            action = "POST",
            payloadJson = """{"liters":50,"amount":350000}""",
        )

        val valid = AuditTrailService.verifyIntegrity(db)
        assertTrue(valid.isValid)
        assertEquals(2, valid.totalEntries)

        // Simulate 1-byte tamper in row 1
        db.sudipDatabaseQueries.tamperAuditPayloadForTest("""{"amount":100001}""", 1L)
        val tampered = AuditTrailService.verifyIntegrity(db)
        assertFalse(tampered.isValid)
        assertEquals(1L, tampered.firstCorruptedSeqNo)
    }

    @Test
    fun sudipBackupEncryptDecryptAndCorruptRollback() {
        val payload = """{"company":"Himalaya Traders","fy":"2083/84","balancePaisa":123456789}"""
        val passphrase = "Sudip@2083#StrongPass!"
        val envelope = BackupArchiveEngine.encryptBackup(payload, passphrase)

        val restored = BackupArchiveEngine.decryptBackup(envelope, passphrase)
        assertEquals(payload, restored)

        // Wrong passphrase must fail
        assertFailsWith<Exception> {
            BackupArchiveEngine.decryptBackup(envelope, "WrongPassphrase")
        }

        // Corrupted ciphertext must fail
        val corrupted = envelope.copy(
            cipherTextHex = envelope.cipherTextHex.replaceRange(0, 2, if (envelope.cipherTextHex.startsWith("00")) "ff" else "00")
        )
        assertFailsWith<Exception> {
            BackupArchiveEngine.decryptBackup(corrupted, passphrase)
        }
    }
}
