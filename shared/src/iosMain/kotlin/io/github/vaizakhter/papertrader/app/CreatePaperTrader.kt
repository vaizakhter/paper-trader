package io.github.vaizakhter.papertrader.app

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import io.github.vaizakhter.papertrader.storage.PaperTraderDatabase
import io.github.vaizakhter.papertrader.storage.SampleOpenings
import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.plugins.websocket.WebSockets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlin.experimental.ExperimentalObjCRefinement
import kotlin.native.HiddenFromObjC

private const val DATABASE_NAME = "sample.db"

fun createPaperTrader(): PaperTrader =
    createPaperTrader { NativeSqliteDriver(PaperTraderDatabase.Schema, DATABASE_NAME) }

/** The app with another database behind it. Scenarios use it to swap only that edge (F-91). */
@OptIn(ExperimentalObjCRefinement::class)
@HiddenFromObjC
fun createPaperTrader(openDriver: () -> SqlDriver): PaperTrader =
    PaperTrader(
        network = HttpClient(Darwin) { install(WebSockets) },
        databaseDispatcher = Dispatchers.IO,
        openDatabase = { SampleOpenings(openDriver()) },
    )
