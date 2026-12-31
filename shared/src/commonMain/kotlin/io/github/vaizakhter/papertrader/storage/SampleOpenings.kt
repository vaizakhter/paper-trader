package io.github.vaizakhter.papertrader.storage

import app.cash.sqldelight.db.SqlDriver

/** Saves one row each time the app opens, to prove the versions (K-15). */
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
