package np.com.sudip.core.db

import app.cash.sqldelight.Query
import app.cash.sqldelight.Transacter
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement

/**
 * Pure Kotlin Multiplatform SqlDriver for unit tests and environments without native SQLite JNI.
 */
class InMemorySqlDriver : SqlDriver {
    private val auditLogs = mutableListOf<MutableList<Any?>>()
    private var nextSeq = 1L

    private class MemoryStatement : SqlPreparedStatement {
        val params = mutableMapOf<Int, Any?>()
        override fun bindBoolean(index: Int, boolean: Boolean?) { params[index] = if (boolean == true) 1L else 0L }
        override fun bindBytes(index: Int, bytes: ByteArray?) { params[index] = bytes }
        override fun bindDouble(index: Int, double: Double?) { params[index] = double }
        override fun bindLong(index: Int, long: Long?) { params[index] = long }
        override fun bindString(index: Int, string: String?) { params[index] = string }
    }

    private class MemoryCursor(private val rows: List<List<Any?>>) : SqlCursor {
        private var idx = -1
        override fun next(): QueryResult<Boolean> {
            idx++
            return QueryResult.Value(idx < rows.size)
        }
        override fun getBoolean(index: Int): Boolean? = (rows[idx][index] as? Long)?.let { it != 0L }
        override fun getBytes(index: Int): ByteArray? = rows[idx][index] as? ByteArray
        override fun getDouble(index: Int): Double? = rows[idx][index] as? Double
        override fun getLong(index: Int): Long? = rows[idx][index] as? Long
        override fun getString(index: Int): String? = rows[idx][index] as? String
    }

    override fun execute(
        identifier: Int?,
        sql: String,
        parameters: Int,
        binders: (SqlPreparedStatement.() -> Unit)?,
    ): QueryResult<Long> {
        val stmt = MemoryStatement().apply { binders?.invoke(this) }
        val norm = sql.trim()
        when {
            norm.startsWith("INSERT INTO audit_log", ignoreCase = true) -> {
                val seq = nextSeq++
                val row = mutableListOf<Any?>(
                    seq,
                    stmt.params[0], stmt.params[1], stmt.params[2], stmt.params[3], stmt.params[4],
                    stmt.params[5], stmt.params[6], stmt.params[7], stmt.params[8], stmt.params[9], stmt.params[10],
                )
                auditLogs.add(row)
                return QueryResult.Value(1L)
            }
            norm.startsWith("UPDATE audit_log SET payload_json", ignoreCase = true) -> {
                val newPayload = stmt.params[0] as String
                val targetSeq = stmt.params[1] as Long
                auditLogs.firstOrNull { it[0] == targetSeq }?.set(9, newPayload)
                return QueryResult.Value(1L)
            }
        }
        return QueryResult.Value(0L)
    }

    override fun <R> executeQuery(
        identifier: Int?,
        sql: String,
        mapper: (SqlCursor) -> QueryResult<R>,
        parameters: Int,
        binders: (SqlPreparedStatement.() -> Unit)?,
    ): QueryResult<R> {
        val norm = sql.trim()
        val rows = when {
            norm.contains("ORDER BY seq_no DESC LIMIT 1", ignoreCase = true) ->
                auditLogs.lastOrNull()?.let { listOf(it) } ?: emptyList()
            norm.contains("FROM audit_log", ignoreCase = true) ->
                auditLogs.toList()
            else -> emptyList()
        }
        return mapper(MemoryCursor(rows))
    }

    override fun newTransaction(): QueryResult<Transacter.Transaction> =
        throw UnsupportedOperationException("InMemorySqlDriver transactions not required")

    override fun currentTransaction(): Transacter.Transaction? = null
    override fun addListener(vararg queryKeys: String, listener: Query.Listener) {}
    override fun removeListener(vararg queryKeys: String, listener: Query.Listener) {}
    override fun notifyListeners(vararg queryKeys: String) {}
    override fun close() {}
}
