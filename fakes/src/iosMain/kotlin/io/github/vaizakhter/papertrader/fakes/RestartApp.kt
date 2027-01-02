package io.github.vaizakhter.papertrader.fakes

import app.cash.sqldelight.driver.native.NativeSqliteDriver
import co.touchlab.sqliter.DatabaseConfiguration
import io.github.vaizakhter.papertrader.app.PaperTrader
import io.github.vaizakhter.papertrader.app.createPaperTrader
import io.github.vaizakhter.papertrader.storage.PaperTraderDatabase
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import platform.Foundation.NSFileManager
import platform.Foundation.NSHomeDirectory
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding
import kotlin.time.Clock

private const val DATABASE = "debug.sqlite"

// Start fresh moves the files into a folder beside them, so a scenario needs its own folder.
private val folder = NSHomeDirectory() + "/Library/Application Support/scenarios"

enum class DatabaseChoice { OPENS, DOES_NOT_OPEN, DOES_NOT_MATCH }

suspend fun restartApp(
    old: PaperTrader,
    scenario: DatabaseChoice?,
): PaperTrader {
    old.close().join()
    if (scenario == null) return createPaperTrader()
    withContext(Dispatchers.IO) { prepareDatabase(scenario) }
    val price = SteadyPrice(Dispatchers.Default)
    return createPaperTrader(
        databaseFolder = folder,
        databaseName = DATABASE,
        socket = price.socket,
        network = FakeNetwork(),
        candles = SteadyCandles(Clock.System),
        connections = price,
    )
}

@OptIn(ExperimentalForeignApi::class)
private fun prepareDatabase(choice: DatabaseChoice) {
    val files = NSFileManager.defaultManager
    files.removeItemAtPath(folder, error = null)
    files.createDirectoryAtPath(folder, true, attributes = null, error = null)
    when (choice) {
        DatabaseChoice.OPENS -> Unit
        DatabaseChoice.DOES_NOT_OPEN -> damageDatabase(files)
        DatabaseChoice.DOES_NOT_MATCH -> saveBalancesWithoutOrders()
    }
}

@OptIn(BetaInteropApi::class)
private fun damageDatabase(files: NSFileManager) {
    val text = NSString.create(string = "This is not a database")
    val content = text.dataUsingEncoding(NSUTF8StringEncoding)
    files.createFileAtPath("$folder/$DATABASE", content, attributes = null)
}

private fun saveBalancesWithoutOrders() {
    val driver =
        NativeSqliteDriver(
            PaperTraderDatabase.Schema,
            DATABASE,
            onConfiguration = {
                val place = DatabaseConfiguration.Extended(basePath = folder)
                it.copy(extendedConfig = place)
            },
        )
    PaperTraderDatabase(driver).walletQueries.start(usd = 950_000, btc = 998_003)
    driver.close()
}
