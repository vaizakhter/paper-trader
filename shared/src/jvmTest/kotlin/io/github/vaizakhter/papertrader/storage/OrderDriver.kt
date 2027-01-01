package io.github.vaizakhter.papertrader.storage

import app.cash.sqldelight.Transacter
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement
import java.io.File
import java.sql.SQLException

internal data class Step(
    val sql: String,
    val done: Boolean,
) {
    val isRead = sql.startsWith("SELECT", ignoreCase = true)
    val isInsert = sql.startsWith("INSERT", ignoreCase = true)
    val isSaved = sql == COMMIT && done

    companion object {
        const val BEGIN = "BEGIN"
        const val COMMIT = "COMMIT"
    }
}

internal class OrderFiles(
    private val phone: TestPhone,
) : DatabaseFiles by TestFiles(phone) {
    var onStep: (Step) -> Unit = {}

    override fun openDriver(): SqlDriver =
        OrderDriver(phone.openDriver(File(phone.folder, DATABASE_NAME))) { onStep(it) }
}

/**
 * TestDriver cannot fail after a commit that is already saved (X-11), so this one runs the
 * transactions itself.
 */
internal class OrderDriver(
    private val driver: TestDriver,
    private val onStep: (Step) -> Unit,
) : SqlDriver by driver {
    private var transaction: OrderTransaction? = null

    override fun execute(
        identifier: Int?,
        sql: String,
        parameters: Int,
        binders: (SqlPreparedStatement.() -> Unit)?,
    ): QueryResult<Long> = step(sql) { driver.execute(identifier, sql, parameters, binders) }

    override fun <R> executeQuery(
        identifier: Int?,
        sql: String,
        mapper: (SqlCursor) -> QueryResult<R>,
        parameters: Int,
        binders: (SqlPreparedStatement.() -> Unit)?,
    ): QueryResult<R> =
        step(sql) { driver.executeQuery(identifier, sql, mapper, parameters, binders) }

    override fun newTransaction(): QueryResult<Transacter.Transaction> {
        val enclosing = transaction
        if (enclosing == null) orRollback { step(Step.BEGIN) { run(Step.BEGIN) } }
        return QueryResult.Value(OrderTransaction(enclosing).also { transaction = it })
    }

    override fun currentTransaction(): Transacter.Transaction? = transaction

    private inner class OrderTransaction(
        override val enclosingTransaction: OrderTransaction?,
    ) : Transacter.Transaction() {
        override fun endTransaction(successful: Boolean): QueryResult<Unit> {
            transaction = enclosingTransaction
            if (enclosingTransaction == null) {
                if (successful) {
                    orRollback { step(Step.COMMIT) { run(Step.COMMIT) } }
                } else {
                    rollback()
                }
            }
            return QueryResult.Unit
        }
    }

    private fun <T> step(
        sql: String,
        action: () -> T,
    ): T {
        onStep(Step(sql.trimStart(), done = false))
        return action().also { onStep(Step(sql.trimStart(), done = true)) }
    }

    private fun orRollback(action: () -> Unit) {
        try {
            action()
        } catch (error: SQLException) {
            rollback()
            throw error
        }
    }

    private fun rollback() {
        try {
            run("ROLLBACK")
        } catch (error: SQLException) {
            // SQLite ends the transaction itself after some errors, such as a full disk.
            if ("no transaction is active" !in error.message.orEmpty()) throw error
        }
    }

    private fun run(sql: String) {
        driver.execute(null, sql, 0)
    }
}
