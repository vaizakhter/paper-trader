package io.github.vaizakhter.papertrader.storage

import app.cash.sqldelight.Query
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlPreparedStatement
import app.cash.sqldelight.driver.jdbc.JdbcDriver
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.sql.SQLException

/**
 * SQLDelight's own file driver opens a new connection for each statement, and a new connection
 * loses `synchronous` and `fullfsync` (F-39). This one keeps a single connection, as on the phone.
 */
internal class TestDriver(
    private val file: File,
    private val phone: TestPhone,
) : JdbcDriver() {
    private val connection = DriverManager.getConnection("jdbc:sqlite:${file.path}")
    private var user: Thread? = null

    var overlaps = 0
        private set
    var closedInPlace: Boolean? = null
        private set

    init {
        // SQLite starts with synchronous=FULL, which would hide that the app never sets it.
        runSql("PRAGMA synchronous=OFF")
        runSql("PRAGMA busy_timeout=0")
        phone.wrongSetting?.let { (name, value) -> runSql("PRAGMA $name=$value") }
        if (phone.diskIsFull) runSql("PRAGMA max_page_count=1")
    }

    fun setting(name: String): String =
        connection.createStatement().use { it.executeQuery("PRAGMA $name").getString(1) }

    override fun getConnection(): Connection = connection

    override fun closeConnection(connection: Connection) = Unit

    override fun close() {
        if (closedInPlace == null) closedInPlace = file.exists()
        connection.close()
    }

    override fun execute(
        identifier: Int?,
        sql: String,
        parameters: Int,
        binders: (SqlPreparedStatement.() -> Unit)?,
    ): QueryResult<Long> = step { super.execute(identifier, kept(sql), parameters, binders) }

    override fun <R> executeQuery(
        identifier: Int?,
        sql: String,
        mapper: (SqlCursor) -> QueryResult<R>,
        parameters: Int,
        binders: (SqlPreparedStatement.() -> Unit)?,
    ): QueryResult<R> =
        step { super.executeQuery(identifier, kept(sql), mapper, parameters, binders) }

    override fun Connection.beginTransaction() =
        step(endsUse = false) { runSql("BEGIN TRANSACTION") }

    override fun Connection.endTransaction() {
        try {
            step(endsUse = true) { runSql("END TRANSACTION") }
        } catch (error: SQLException) {
            // SQLDelight keeps a transaction open when its end fails, and joins the next one to it.
            rollbackTransaction()
            transaction = null
            throw error
        }
    }

    override fun Connection.rollbackTransaction() {
        runSql("ROLLBACK TRANSACTION")
        user = null
    }

    override fun addListener(
        vararg queryKeys: String,
        listener: Query.Listener,
    ) = Unit

    override fun removeListener(
        vararg queryKeys: String,
        listener: Query.Listener,
    ) = Unit

    override fun notifyListeners(vararg queryKeys: String) = Unit

    private fun <T> step(
        endsUse: Boolean = transaction == null,
        action: () -> T,
    ): T {
        synchronized(this) {
            if (user != null && user != Thread.currentThread()) overlaps++
            user = Thread.currentThread()
        }
        phone.threads += Thread.currentThread()
        phone.beforeEachStep()
        if (phone.stepsBeforeDiskFails-- <= 0) throw SQLException("The disk fails in this test")
        val result = action()
        if (endsUse) user = null
        return result
    }

    private fun kept(sql: String): String {
        val (name, value) = phone.wrongSetting ?: return sql
        return sql.replace(Regex("(PRAGMA\\s+$name\\s*=\\s*)\\w+", RegexOption.IGNORE_CASE)) {
            it.groupValues[1] + value
        }
    }

    private fun runSql(sql: String) {
        connection.createStatement().use { it.execute(sql) }
    }
}
