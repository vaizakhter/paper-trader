package io.github.vaizakhter.papertrader.app

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import io.github.vaizakhter.papertrader.price.createBinanceClient
import io.github.vaizakhter.papertrader.storage.PaperTraderDatabase
import io.github.vaizakhter.papertrader.storage.SampleOpenings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlin.experimental.ExperimentalObjCRefinement
import kotlin.native.HiddenFromObjC

private const val DATABASE_NAME = "sample.db"

fun createPaperTrader(): PaperTrader =
    createPaperTrader { NativeSqliteDriver(PaperTraderDatabase.Schema, DATABASE_NAME) }

@OptIn(ExperimentalObjCRefinement::class)
@HiddenFromObjC
fun createPaperTrader(openDriver: () -> SqlDriver): PaperTrader =
    PaperTrader(
        network = createBinanceClient(),
        databaseDispatcher = Dispatchers.IO,
        openDatabase = { SampleOpenings(openDriver()) },
    )
