package io.github.vaizakhter.papertrader.fakes

import app.cash.sqldelight.driver.native.NativeSqliteDriver
import io.github.vaizakhter.papertrader.app.PaperTrader
import io.github.vaizakhter.papertrader.app.createPaperTrader
import io.github.vaizakhter.papertrader.storage.PaperTraderDatabase

/** The "Database" row of the debug page's Scenarios. */
enum class DatabaseChoice { OPENS, DOES_NOT_OPEN }

/** The real app with a fake edge, and always with its own database file (F-91, F-92). */
fun createScenarioApp(database: DatabaseChoice): PaperTrader =
    createPaperTrader {
        when (database) {
            DatabaseChoice.OPENS -> {
                NativeSqliteDriver(PaperTraderDatabase.Schema, "debug.sqlite")
            }

            DatabaseChoice.DOES_NOT_OPEN -> {
                error("Scenarios: the database does not open")
            }
        }
    }
