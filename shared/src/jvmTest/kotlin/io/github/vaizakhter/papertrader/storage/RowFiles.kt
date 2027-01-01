package io.github.vaizakhter.papertrader.storage

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement
import java.io.File

internal class RowFiles(
    private val phone: TestPhone,
) : DatabaseFiles by TestFiles(phone) {
    var beforeEachRow: () -> Unit = {}

    override fun openDriver(): SqlDriver =
        RowDriver(phone.openDriver(File(phone.folder, DATABASE_NAME))) { beforeEachRow() }
}

private class RowDriver(
    private val driver: SqlDriver,
    private val beforeEachRow: () -> Unit,
) : SqlDriver by driver {
    override fun <R> executeQuery(
        identifier: Int?,
        sql: String,
        mapper: (SqlCursor) -> QueryResult<R>,
        parameters: Int,
        binders: (SqlPreparedStatement.() -> Unit)?,
    ): QueryResult<R> =
        driver.executeQuery(
            identifier,
            sql,
            { mapper(RowCursor(it, beforeEachRow)) },
            parameters,
            binders,
        )
}

private class RowCursor(
    private val cursor: SqlCursor,
    private val beforeEachRow: () -> Unit,
) : SqlCursor by cursor {
    override fun next(): QueryResult<Boolean> {
        beforeEachRow()
        return cursor.next()
    }
}
