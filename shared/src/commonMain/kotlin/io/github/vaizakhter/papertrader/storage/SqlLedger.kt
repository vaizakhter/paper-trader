package io.github.vaizakhter.papertrader.storage

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import io.github.vaizakhter.papertrader.money.Balances
import io.github.vaizakhter.papertrader.money.Cents
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Satoshis
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Clock
import kotlin.time.Instant

internal val STARTING_BALANCES = Balances(Cents(1_000_000), Satoshis(0))

// SQLite reads FULL back as 2, and ON as 1.
private val SAFE_SETTINGS = mapOf("journal_mode" to "wal", "synchronous" to "2", "fullfsync" to "1")

internal class SqlLedger(
    private val files: DatabaseFiles,
    private val clock: Clock,
    dispatcher: CoroutineDispatcher,
) : Ledger {
    private val oneAtATime = dispatcher.limitedParallelism(1)
    private val oldData = OldData(files, clock)
    private var openDriver: SqlDriver? = null
    private val mutableWallet = MutableStateFlow<Wallet?>(null)
    override val wallet: StateFlow<Wallet?> = mutableWallet.asStateFlow()

    override suspend fun open(): OpenResult = withContext(oneAtATime) { reopen {} }

    override suspend fun startFresh(): OpenResult =
        withContext(oneAtATime) { reopen { oldData.moveDatabase() } }

    override suspend fun saveLastPrice(last: LastPrice): Boolean =
        withContext(oneAtATime) {
            val driver = openDriver ?: return@withContext false
            // Each driver throws its own kind of exception (K-6).
            try {
                PaperTraderDatabase(driver)
                    .walletQueries
                    .saveLastPrice(last.price.cents, last.at.toEpochMilliseconds())
            } catch (_: Exception) {
                return@withContext false
            }
            mutableWallet.value = mutableWallet.value?.copy(lastPrice = last)
            true
        }

    override suspend fun saveCandles(
        interval: String,
        candles: List<SavedCandle>,
        fetchedAt: Instant,
    ): Boolean =
        withContext(oneAtATime) {
            val driver = openDriver ?: return@withContext false
            SavedCandles(PaperTraderDatabase(driver).candlesQueries)
                .save(interval, candles, fetchedAt)
        }

    override suspend fun readCandles(interval: String): SavedCandleSet? =
        withContext(oneAtATime) {
            val driver = openDriver ?: return@withContext null
            SavedCandles(PaperTraderDatabase(driver).candlesQueries).read(interval)
        }

    // Nothing can be read while the database is closed, so the order may be saved already (F-66).
    override suspend fun save(
        order: OrderRequest,
        price: Price?,
    ): SaveResult =
        withContext(oneAtATime) {
            val driver = openDriver ?: return@withContext SaveResult.Unknown
            SaveOrder(PaperTraderDatabase(driver), clock) { mutableWallet.value = it }
                .save(order, price)
        }

    // null only means "not saved". SM-5 then says that nothing was traded, so a database that
    // cannot be read is an error here.
    override suspend fun find(id: String): SavedOrder? =
        withContext(oneAtATime) {
            val driver = checkNotNull(openDriver) { "The database is not open" }
            SavedOrders(PaperTraderDatabase(driver).ordersQueries).find(id)
        }

    // Each driver throws its own kind of exception (K-6).
    private fun reopen(beforeOpening: () -> Unit): OpenResult =
        try {
            closeDatabase()
            beforeOpening()
            oldData.finishMove()
            check(!mainFileIsLost()) { "The main file is lost, and its wal file has data" }
            openDatabase()
        } catch (_: Exception) {
            OpenResult.CannotOpen
        }

    // SQLite deletes a wal file beside an empty main file, and the newest trades are in it (F-27).
    private fun mainFileIsLost(): Boolean =
        files.size(files.databaseName) == 0L && files.size("${files.databaseName}-wal") > 0

    override fun close(): Job = CoroutineScope(oneAtATime).launch { closeDatabase() }

    private fun closeDatabase() {
        val driver = openDriver
        openDriver = null
        mutableWallet.value = null
        driver?.close()
    }

    private fun openDatabase(): OpenResult {
        val driver = files.openDriver()
        val checkedWallet =
            try {
                prepare(driver)
            } catch (error: Exception) {
                driver.close()
                throw error
            }
        if (checkedWallet == null) {
            driver.close()
            return OpenResult.DoesNotMatch
        }
        mutableWallet.value = checkedWallet
        openDriver = driver
        return OpenResult.Ready
    }
}

// The iOS driver reads on a second connection, except inside a transaction. The settings
// belong to one connection, so they are read back inside a transaction.
private fun prepare(driver: SqlDriver): Wallet? {
    val database = PaperTraderDatabase(driver)
    val newest = PaperTraderDatabase.Schema.version
    val version = database.transactionWithResult { driver.read("user_version").toLong() }
    check(version in 0..newest) { "The database has version $version" }
    // SQLite answers this setting with a row, and the iOS driver refuses a row from `execute`.
    driver.read("journal_mode = WAL")
    driver.set("synchronous", "FULL")
    driver.set("fullfsync", "ON")
    return database.transactionWithResult {
        for ((name, safe) in SAFE_SETTINGS) {
            val actual = driver.read(name)
            check(actual == safe) { "$name is $actual" }
        }
        if (version == 0L) {
            PaperTraderDatabase.Schema.create(driver)
            database.walletQueries.start(
                usd = STARTING_BALANCES.usd.value,
                btc = STARTING_BALANCES.btc.value,
            )
        } else if (version < newest) {
            PaperTraderDatabase.Schema.migrate(driver, version, newest)
        }
        // SQLite reports a read-only file only at a write, so this also runs for an old file (X-12).
        driver.set("user_version", "$newest")
        database.readWallet().takeIf { Balances(it.usd, it.btc) == database.replayOrders() }
    }
}

private fun PaperTraderDatabase.replayOrders(): Balances? =
    SavedOrders(ordersQueries).replay(STARTING_BALANCES)

internal fun PaperTraderDatabase.readWallet(): Wallet =
    walletQueries.read(::walletOf).executeAsOne()

private fun walletOf(
    usd: Long,
    btc: Long,
    lastPrice: Long?,
    lastPriceAt: Long?,
): Wallet {
    val last =
        if (lastPrice == null || lastPriceAt == null) {
            null
        } else {
            check(lastPrice > 0) { "The last price is $lastPrice" }
            LastPrice(Price(lastPrice), Instant.fromEpochMilliseconds(lastPriceAt))
        }
    return Wallet(Cents(usd), Satoshis(btc), last)
}

private fun SqlDriver.set(
    name: String,
    value: String,
) {
    execute(null, "PRAGMA $name = $value", 0)
}

private fun SqlDriver.read(pragma: String): String =
    executeQuery(
        identifier = null,
        sql = "PRAGMA $pragma",
        mapper = { cursor ->
            cursor.next()
            QueryResult.Value(checkNotNull(cursor.getString(0)))
        },
        parameters = 0,
    ).value
