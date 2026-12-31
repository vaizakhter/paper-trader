package io.github.vaizakhter.papertrader.storage

import app.cash.sqldelight.db.SqlDriver

internal class SampleOpenings(
    driver: SqlDriver,
) {
    private val queries = PaperTraderDatabase(driver).sampleOpeningQueries

    fun add(): Long =
        queries.transactionWithResult {
            queries.add()
            queries.count().executeAsOne()
        }
}
