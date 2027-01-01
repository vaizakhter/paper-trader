package io.github.vaizakhter.papertrader.storage

import app.cash.sqldelight.db.SqlDriver

internal const val DATABASE_NAME = "paper-trader.db"

internal interface DatabaseFiles {
    val databaseName: String get() = DATABASE_NAME

    fun openDriver(): SqlDriver

    fun exists(path: String): Boolean

    fun size(path: String): Long

    fun move(
        from: String,
        to: String,
    )
}
