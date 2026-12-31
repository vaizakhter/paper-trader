package io.github.vaizakhter.papertrader.app

import app.cash.sqldelight.driver.native.NativeSqliteDriver
import io.github.vaizakhter.papertrader.storage.PaperTraderDatabase
import io.github.vaizakhter.papertrader.storage.SampleOpenings
import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.plugins.websocket.WebSockets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO

private const val DATABASE_NAME = "sample.db"

fun createPaperTrader(): PaperTrader =
    PaperTrader(
        network = HttpClient(Darwin) { install(WebSockets) },
        databaseDispatcher = Dispatchers.IO,
        openDatabase = {
            SampleOpenings(NativeSqliteDriver(PaperTraderDatabase.Schema, DATABASE_NAME))
        },
    )
