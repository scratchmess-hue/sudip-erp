package np.com.sudip.core.db

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlSchema

data class AuditLogRow(
    val seq_no: Long,
    val timestamp_utc: String,
    val bs_date: String,
    val user_id: String,
    val role: String,
    val sector_id: String,
    val entity_type: String,
    val entity_id: String,
    val action: String,
    val payload_json: String,
    val prev_hash: String,
    val entry_hash: String,
)

interface SudipQueryWrapper<T : Any> {
    fun executeAsList(): List<T>
    fun executeAsOneOrNull(): T?
}

class SudipDatabaseQueries(private val driver: SqlDriver) {

    fun insertAuditLog(
        timestamp_utc: String,
        bs_date: String,
        user_id: String,
        role: String,
        sector_id: String,
        entity_type: String,
        entity_id: String,
        action: String,
        payload_json: String,
        prev_hash: String,
        entry_hash: String,
    ) {
        driver.execute(
            identifier = null,
            sql = """
                INSERT INTO audit_log(timestamp_utc, bs_date, user_id, role, sector_id, entity_type, entity_id, action, payload_json, prev_hash, entry_hash)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
            parameters = 11,
        ) {
            bindString(0, timestamp_utc)
            bindString(1, bs_date)
            bindString(2, user_id)
            bindString(3, role)
            bindString(4, sector_id)
            bindString(5, entity_type)
            bindString(6, entity_id)
            bindString(7, action)
            bindString(8, payload_json)
            bindString(9, prev_hash)
            bindString(10, entry_hash)
        }
    }

    fun selectLastAuditLog(): SudipQueryWrapper<AuditLogRow> = object : SudipQueryWrapper<AuditLogRow> {
        override fun executeAsList(): List<AuditLogRow> = queryAuditLogs("SELECT * FROM audit_log ORDER BY seq_no DESC LIMIT 1")
        override fun executeAsOneOrNull(): AuditLogRow? = executeAsList().firstOrNull()
    }

    fun selectAllAuditLogs(): SudipQueryWrapper<AuditLogRow> = object : SudipQueryWrapper<AuditLogRow> {
        override fun executeAsList(): List<AuditLogRow> = queryAuditLogs("SELECT * FROM audit_log ORDER BY seq_no ASC")
        override fun executeAsOneOrNull(): AuditLogRow? = executeAsList().firstOrNull()
    }

    fun tamperAuditPayloadForTest(payload_json: String, seq_no: Long) {
        driver.execute(
            identifier = null,
            sql = "UPDATE audit_log SET payload_json = ? WHERE seq_no = ?",
            parameters = 2,
        ) {
            bindString(0, payload_json)
            bindLong(1, seq_no)
        }
    }

    private fun queryAuditLogs(sql: String): List<AuditLogRow> =
        driver.executeQuery(
            identifier = null,
            sql = sql,
            mapper = { cursor: SqlCursor ->
                val list = mutableListOf<AuditLogRow>()
                while (cursor.next().value) {
                    list += AuditLogRow(
                        seq_no = cursor.getLong(0)!!,
                        timestamp_utc = cursor.getString(1)!!,
                        bs_date = cursor.getString(2)!!,
                        user_id = cursor.getString(3)!!,
                        role = cursor.getString(4)!!,
                        sector_id = cursor.getString(5)!!,
                        entity_type = cursor.getString(6)!!,
                        entity_id = cursor.getString(7)!!,
                        action = cursor.getString(8)!!,
                        payload_json = cursor.getString(9)!!,
                        prev_hash = cursor.getString(10)!!,
                        entry_hash = cursor.getString(11)!!,
                    )
                }
                QueryResult.Value(list)
            },
            parameters = 0,
        ).value
}

class SudipDatabase(val driver: SqlDriver) {
    val sudipDatabaseQueries: SudipDatabaseQueries = SudipDatabaseQueries(driver)

    object Schema : SqlSchema<QueryResult.Value<Unit>> {
        override val version: Long = 1L

        override fun create(driver: SqlDriver): QueryResult.Value<Unit> {
            val statements = listOf(
                "CREATE TABLE IF NOT EXISTS accounts (id TEXT NOT NULL PRIMARY KEY, code TEXT NOT NULL, name_en TEXT NOT NULL, name_ne TEXT NOT NULL, type TEXT NOT NULL, parent_id TEXT, is_cash_or_bank INTEGER NOT NULL DEFAULT 0, is_current INTEGER NOT NULL DEFAULT 1)",
                "CREATE TABLE IF NOT EXISTS journal_entries (id TEXT NOT NULL PRIMARY KEY, voucher_number TEXT NOT NULL, voucher_type TEXT NOT NULL, sector_id TEXT NOT NULL, bs_date TEXT NOT NULL, ad_date TEXT NOT NULL, narration TEXT NOT NULL, is_memo INTEGER NOT NULL DEFAULT 0, created_at_utc TEXT NOT NULL)",
                "CREATE TABLE IF NOT EXISTS journal_lines (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, entry_id TEXT NOT NULL REFERENCES journal_entries(id) ON DELETE CASCADE, account_id TEXT NOT NULL REFERENCES accounts(id), debit_paisa INTEGER NOT NULL, credit_paisa INTEGER NOT NULL, currency TEXT NOT NULL DEFAULT 'NPR', cost_centre_id TEXT, party_id TEXT, narration TEXT NOT NULL DEFAULT '')",
                "CREATE TABLE IF NOT EXISTS audit_log (seq_no INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, timestamp_utc TEXT NOT NULL, bs_date TEXT NOT NULL, user_id TEXT NOT NULL, role TEXT NOT NULL, sector_id TEXT NOT NULL, entity_type TEXT NOT NULL, entity_id TEXT NOT NULL, action TEXT NOT NULL, payload_json TEXT NOT NULL, prev_hash TEXT NOT NULL, entry_hash TEXT NOT NULL)",
                "CREATE TABLE IF NOT EXISTS sector_events (id TEXT NOT NULL PRIMARY KEY, sector_id TEXT NOT NULL, event_type TEXT NOT NULL, bs_date TEXT NOT NULL, ad_date TEXT NOT NULL, payload_json TEXT NOT NULL, gl_entry_id TEXT NOT NULL)",
                "CREATE TABLE IF NOT EXISTS cbms_queue (id TEXT NOT NULL PRIMARY KEY, invoice_no TEXT NOT NULL, bs_date TEXT NOT NULL, payload_json TEXT NOT NULL, status TEXT NOT NULL DEFAULT 'PENDING', retry_count INTEGER NOT NULL DEFAULT 0)",
                "CREATE TABLE IF NOT EXISTS rbac_users (id TEXT NOT NULL PRIMARY KEY, username TEXT NOT NULL UNIQUE, display_name TEXT NOT NULL, role TEXT NOT NULL, pin_hash TEXT NOT NULL, active INTEGER NOT NULL DEFAULT 1)",
                "CREATE TABLE IF NOT EXISTS app_settings (key TEXT NOT NULL PRIMARY KEY, value TEXT NOT NULL)",
            )
            statements.forEach { sql -> driver.execute(null, sql, 0) }
            return QueryResult.Unit
        }

        override fun migrate(
            driver: SqlDriver,
            oldVersion: Long,
            newVersion: Long,
            vararg callbacks: app.cash.sqldelight.db.AfterVersion,
        ): QueryResult.Value<Unit> = QueryResult.Unit
    }
}
