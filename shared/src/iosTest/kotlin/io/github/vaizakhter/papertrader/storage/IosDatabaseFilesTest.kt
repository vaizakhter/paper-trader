package io.github.vaizakhter.papertrader.storage

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import co.touchlab.sqliter.DatabaseConfiguration
import co.touchlab.sqliter.JournalMode
import io.github.vaizakhter.papertrader.money.Amount
import io.github.vaizakhter.papertrader.money.Cents
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Satoshis
import io.github.vaizakhter.papertrader.money.Side
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.toKString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.test.runTest
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSHomeDirectory
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding
import platform.Foundation.dataWithContentsOfFile
import platform.posix.F_GETPATH
import platform.posix.PATH_MAX
import platform.posix.S_IRUSR
import platform.posix.S_IRWXU
import platform.posix.S_IXUSR
import platform.posix.chmod
import platform.posix.fcntl
import platform.posix.getdtablesize
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

@OptIn(ExperimentalForeignApi::class)
internal class IosDatabaseFilesTest {
    // F-34 names this folder.
    private val folder = NSHomeDirectory() + "/Library/Application Support"
    private val manager = NSFileManager.defaultManager
    private val clock =
        object : Clock {
            override fun now(): Instant = Instant.parse("2026-12-31T14:32:00Z")
        }

    // B-3: $10,000.00 and 0 BTC.
    private val newUser = Wallet(Cents(1_000_000), Satoshis(0), lastPrice = null)
    private val lastPrice =
        LastPrice(Price(5_107_505), Instant.parse("2026-12-31T14:32:08.123Z"))

    private val firstAt = lastPrice.at - 10.minutes

    // Source: the tables of version 1, before version 2 added the candle table.
    private val version1Tables =
        listOf(
            """
            CREATE TABLE sampleOpening (
                id INTEGER PRIMARY KEY AUTOINCREMENT
            )
            """,
            """
            CREATE TABLE orders (
                number INTEGER PRIMARY KEY,
                id TEXT NOT NULL UNIQUE CHECK (id != ''),
                status TEXT NOT NULL,
                reason TEXT,
                side TEXT NOT NULL CHECK (side IN ('buy', 'sell')),
                asked_unit TEXT NOT NULL CHECK (asked_unit IN ('usd', 'btc')),
                asked INTEGER NOT NULL CHECK (asked > 0),
                usd INTEGER,
                btc INTEGER,
                price INTEGER,
                at INTEGER NOT NULL,
                usd_after INTEGER,
                btc_after INTEGER,
                CHECK (
                    (
                        status = 'filled' AND reason IS NULL
                        AND usd IS NOT NULL AND usd > 0
                        AND btc IS NOT NULL AND btc > 0
                        AND price IS NOT NULL AND price > 0
                        AND usd_after IS NOT NULL AND usd_after >= 0
                        AND btc_after IS NOT NULL AND btc_after >= 0
                    ) OR (
                        status = 'not_filled' AND reason IS NOT NULL
                        AND usd IS NULL AND btc IS NULL AND price IS NULL
                        AND usd_after IS NULL AND btc_after IS NULL
                    )
                )
            )
            """,
            """
            CREATE TABLE wallet (
                usd INTEGER NOT NULL CHECK (usd >= 0),
                btc INTEGER NOT NULL CHECK (btc >= 0),
                last_price INTEGER,
                last_price_at INTEGER
            )
            """,
        )

    // Source: Worked money examples at $51,075.05 (F-15) and Fields of a saved order (F-29).
    private val version1Orders =
        listOf(
            SavedOrder(
                number = 1,
                id = "first",
                side = Side.Buy,
                asked = Amount.Usd(Cents(50_000)),
                at = firstAt,
                outcome =
                    Outcome.Filled(
                        usd = Cents(50_000),
                        btc = Satoshis(978_951),
                        price = Price(5_107_505),
                        usdAfter = Cents(950_000),
                        btcAfter = Satoshis(978_951),
                    ),
            ),
            SavedOrder(
                number = 2,
                id = "second",
                side = Side.Buy,
                asked = Amount.Usd(Cents(499)),
                at = firstAt + 1.minutes,
                outcome = Outcome.NotFilled(Reason.UnderMinimum),
            ),
            SavedOrder(
                number = 3,
                id = "third",
                side = Side.Sell,
                asked = Amount.Btc(Satoshis(500_000)),
                at = firstAt + 2.minutes,
                outcome =
                    Outcome.Filled(
                        usd = Cents(25_537),
                        btc = Satoshis(500_000),
                        price = Price(5_107_505),
                        usdAfter = Cents(975_537),
                        btcAfter = Satoshis(478_951),
                    ),
            ),
            SavedOrder(
                number = 4,
                id = "fourth",
                side = Side.Buy,
                asked = Amount.Usd(Cents(60_000)),
                at = firstAt + 3.minutes,
                outcome = Outcome.NotFilled(Reason.PriceLost),
            ),
            SavedOrder(
                number = 5,
                id = "fifth",
                side = Side.Buy,
                asked = Amount.Usd(Cents(50_000)),
                at = firstAt + 4.minutes,
                outcome =
                    Outcome.Filled(
                        usd = Cents(50_000),
                        btc = Satoshis(978_951),
                        price = Price(5_107_505),
                        usdAfter = Cents(925_537),
                        btcAfter = Satoshis(1_457_902),
                    ),
            ),
        )

    private val version1Wallet =
        Wallet(
            Cents(925_537),
            Satoshis(1_457_902),
            LastPrice(Price(5_110_000), lastPrice.at),
        )

    private val drivers = mutableListOf<SqlDriver>()
    private val files =
        object : DatabaseFiles by IosDatabaseFiles() {
            override fun openDriver(): SqlDriver =
                IosDatabaseFiles().openDriver().also { drivers += it }
        }

    @BeforeTest
    fun startWithoutFiles() = deleteFiles()

    @AfterTest
    fun closeAndDelete() {
        closeApp()
        deleteFiles()
    }

    @Test
    fun `F-34 the database is in Application Support`() =
        runTest {
            assertEquals(OpenResult.Ready, newLedger().open())

            assertTrue(manager.fileExistsAtPath("$folder/paper-trader.db"))
        }

    // The driver reads on a second connection, except in a transaction.
    // SQLite answers 2 for synchronous=FULL and 1 for fullfsync=ON.
    @Test
    fun `F-39 both connections have the safe settings`() =
        runTest {
            newLedger().open()

            val names = listOf("journal_mode", "synchronous", "fullfsync")
            val safe = listOf("wal", "2", "1")
            val saving =
                PaperTraderDatabase(drivers.last()).transactionWithResult {
                    names.map { setting(it) }
                }
            assertEquals(safe, saving)
            assertEquals(safe, names.map { setting(it) })
        }

    @Test
    fun `B-8 the last price survives a restart`() =
        runTest {
            val ledger = newLedger()
            ledger.open()
            assertEquals(newUser, ledger.wallet.value)
            assertTrue(ledger.saveLastPrice(lastPrice))
            closeApp()

            val restarted = newLedger()

            assertEquals(OpenResult.Ready, restarted.open())
            assertEquals(newUser.copy(lastPrice = lastPrice), restarted.wallet.value)
        }

    @Test
    fun `F-35 Start fresh keeps a damaged file and starts a new user`() =
        runTest {
            val content = damage()
            val ledger = newLedger()
            assertEquals(OpenResult.CannotOpen, ledger.open())
            assertEquals(content, read("paper-trader.db"))

            assertEquals(OpenResult.Ready, ledger.startFresh())

            assertEquals(newUser, ledger.wallet.value)
            assertEquals(content, read("old-data/2026-12-31T14-32-00Z/paper-trader.db"))
        }

    @Test
    fun `F-35 Start fresh of an open database keeps its last price`() =
        runTest {
            val ledger = newLedger()
            ledger.open()
            ledger.saveLastPrice(lastPrice)

            assertEquals(OpenResult.Ready, ledger.startFresh())

            assertEquals(newUser, ledger.wallet.value)
            closeApp()
            deleteFile("paper-trader.db")
            files.move("old-data/2026-12-31T14-32-00Z/paper-trader.db", "paper-trader.db")
            val old = newLedger()
            old.open()
            assertEquals(newUser.copy(lastPrice = lastPrice), old.wallet.value)
        }

    @Test
    fun `F-35 a move never replaces a file and fails without one`() {
        val content = damage()
        files.move("paper-trader.db", "old-data/a/paper-trader.db")
        assertFalse(files.exists("paper-trader.db"))
        assertTrue(files.exists("old-data/a"))
        assertFails { files.move("paper-trader.db", "old-data/b/paper-trader.db") }
        manager.createFileAtPath("$folder/paper-trader.db", contents = null, attributes = null)

        assertFails { files.move("paper-trader.db", "old-data/a/paper-trader.db") }

        assertEquals(content, read("old-data/a/paper-trader.db"))
        assertTrue(files.exists("paper-trader.db"))
    }

    @Test
    fun `X-12 a file from a newer version with another journal mode is not changed`() =
        runTest {
            createNewerVersion()
            val content = read("paper-trader.db")
            val ledger = newLedger()

            assertEquals(OpenResult.CannotOpen, ledger.open())

            assertEquals(null, ledger.wallet.value)
            closeApp()
            assertEquals(content, read("paper-trader.db"))
        }

    @Test
    fun `X-12 a version 1 file with orders is upgraded and keeps all its data`() =
        runTest {
            createVersion1()
            val ledger = newLedger()

            assertEquals(OpenResult.Ready, ledger.open())

            assertEquals(version1Wallet, ledger.wallet.value)
            val database = PaperTraderDatabase(drivers.last())
            val orders = SavedOrders(database.ordersQueries)
            for (expected in version1Orders) {
                assertEquals(expected, orders.find(expected.id))
            }
            assertEquals("2", setting("user_version"))
            assertEquals(
                0,
                database.candlesQueries
                    .byInterval("15m")
                    .executeAsList()
                    .size,
            )
        }

    @Test
    fun `F-39 an open that fails leaves no connection open`() =
        runTest {
            val waysToFail =
                mapOf<String, () -> Unit>(
                    "damaged" to { damage() },
                    "newer version" to { createNewerVersion() },
                    "read-only folder" to { createInReadOnlyFolder() },
                )
            newLedger().open()
            assertTrue(openDatabaseFiles().isNotEmpty())
            closeApp()
            for ((case, prepare) in waysToFail) {
                deleteFiles()
                prepare()
                assertEquals(emptyList(), openDatabaseFiles(), case)

                assertEquals(OpenResult.CannotOpen, newLedger().open(), case)

                assertEquals(emptyList(), openDatabaseFiles(), case)
            }
        }

    @Test
    fun `F-27 a lost main file with data in the wal file does not open and nothing changes`() =
        runTest {
            val trade = data("A trade")
            for (main in listOf(null, NSData())) {
                deleteFiles()
                main?.let { write("paper-trader.db", it) }
                write("paper-trader.db-wal", trade)

                assertEquals(OpenResult.CannotOpen, newLedger().open())

                assertEquals(main != null, files.exists("paper-trader.db"))
                assertEquals(trade, read("paper-trader.db-wal"))
                assertFalse(files.exists("old-data"))
            }
        }

    // Source: "Worked money examples". $500.00 at $51,075.05 is 978,951 satoshis.
    @Test
    fun `F-21 a filled and a refused order survive a restart`() =
        runTest {
            val ledger = newLedger()
            ledger.open()
            val filled = ledger.save(buyFor(50_000), lastPrice.price)
            val refused = ledger.save(buyFor(499), lastPrice.price)
            val last = LastPrice(lastPrice.price, clock.now())
            val wallet = Wallet(Cents(950_000), Satoshis(978_951), last)
            assertEquals(wallet, ledger.wallet.value)
            assertEquals(SaveResult.NotFilled(Reason.UnderMinimum), refused)
            closeApp()

            val restarted = newLedger()
            restarted.open()

            assertEquals(wallet, restarted.wallet.value)
            assertEquals(filled, restarted.save(buyFor(50_000), price = null))
            assertEquals(refused, restarted.save(buyFor(499), lastPrice.price))
        }

    // Only the real driver shows how a transaction ends after SQLite itself has ended it (X-10).
    @Test
    fun `X-10 a full disk changes nothing and orders fill again when there is room`() =
        runTest {
            val ledger = newLedger()
            ledger.open()
            limitPages(setting("page_count"))
            var before = ledger.wallet.value
            var number = 0
            var result: SaveResult
            do {
                before = ledger.wallet.value
                result = ledger.save(buyFor(500, id = "${number++}"), lastPrice.price)
            } while (result is SaveResult.Filled && number < 500)

            assertEquals(SaveResult.NotFilled(Reason.SaveFailed), result)
            assertEquals(before, ledger.wallet.value)
            limitPages("1000000")
            val next = ledger.save(buyFor(500, id = "room again"), lastPrice.price)
            assertTrue(next is SaveResult.Filled)
            assertEquals(
                before?.usd?.value,
                ledger.wallet.value
                    ?.usd
                    ?.value
                    ?.plus(500),
            )
        }

    private fun buyFor(
        cents: Long,
        id: String = "$cents",
    ) = OrderRequest(id, Side.Buy, Amount.Usd(Cents(cents)), wholeBalance = false)

    // The limit belongs to one connection, and only a transaction uses the one that saves.
    private fun limitPages(pages: String?) {
        PaperTraderDatabase(drivers.last()).transaction { setting("max_page_count = $pages") }
    }

    private fun openDatabaseFiles(): List<String> =
        memScoped {
            val path = allocArray<ByteVar>(PATH_MAX)
            (0 until getdtablesize())
                .mapNotNull { if (fcntl(it, F_GETPATH, path) == 0) path.toKString() else null }
                .filter { "paper-trader.db" in it }
        }

    private fun allowWriting(allowed: Boolean) {
        val mode = if (allowed) S_IRWXU else S_IRUSR or S_IXUSR
        assertEquals(0, chmod(folder, mode.toUShort()))
    }

    // SQLite cannot make its journal file here, so the change to WAL itself fails.
    private fun createInReadOnlyFolder() {
        createFile(version = 1)
        allowWriting(false)
    }

    private fun newLedger(): Ledger = SqlLedger(files, clock, Dispatchers.IO)

    private fun closeApp() {
        drivers.forEach { it.close() }
        drivers.clear()
    }

    private fun setting(name: String): String? =
        drivers
            .last()
            .executeQuery(
                identifier = null,
                sql = "PRAGMA $name",
                mapper = { cursor ->
                    cursor.next()
                    QueryResult.Value(cursor.getString(0))
                },
                parameters = 0,
            ).value

    private fun createNewerVersion() =
        createFile(version = PaperTraderDatabase.Schema.version.toInt() + 1)

    private fun createVersion1() {
        val driver =
            NativeSqliteDriver(
                DatabaseConfiguration(
                    name = "paper-trader.db",
                    version = 1,
                    create = { connection ->
                        version1Tables.forEach { connection.rawExecSql(it.trimIndent()) }
                    },
                    journalMode = JournalMode.WAL,
                    extendedConfig = DatabaseConfiguration.Extended(basePath = folder),
                ),
            )
        driver.execute(
            null,
            "INSERT INTO wallet (usd, btc, last_price, last_price_at) " +
                "VALUES (925537, 1457902, 5110000, " +
                "${lastPrice.at.toEpochMilliseconds()})",
            0,
        )
        version1OrderInserts.forEach { driver.execute(null, it, 0) }
        driver.close()
    }

    private val version1OrderInserts =
        listOf(
            "INSERT INTO orders VALUES " +
                "(1, 'first', 'filled', NULL, 'buy', 'usd', 50000, 50000, 978951, " +
                "5107505, ${at(0)}, 950000, 978951)",
            "INSERT INTO orders VALUES " +
                "(2, 'second', 'not_filled', 'under_minimum', 'buy', 'usd', 499, " +
                "NULL, NULL, NULL, ${at(1)}, NULL, NULL)",
            "INSERT INTO orders VALUES " +
                "(3, 'third', 'filled', NULL, 'sell', 'btc', 500000, 25537, 500000, " +
                "5107505, ${at(2)}, 975537, 478951)",
            "INSERT INTO orders VALUES " +
                "(4, 'fourth', 'not_filled', 'price_lost', 'buy', 'usd', 60000, " +
                "NULL, NULL, NULL, ${at(3)}, NULL, NULL)",
            "INSERT INTO orders VALUES " +
                "(5, 'fifth', 'filled', NULL, 'buy', 'usd', 50000, 50000, 978951, " +
                "5107505, ${at(4)}, 925537, 1457902)",
        )

    private fun at(minute: Int): Long = (firstAt + minute.minutes).toEpochMilliseconds()

    private fun createFile(version: Int) {
        val driver =
            NativeSqliteDriver(
                DatabaseConfiguration(
                    name = "paper-trader.db",
                    version = version,
                    create = { it.rawExecSql("CREATE TABLE newer (id INTEGER)") },
                    journalMode = JournalMode.DELETE,
                    extendedConfig = DatabaseConfiguration.Extended(basePath = folder),
                ),
            )
        driver.execute(null, "INSERT INTO newer VALUES (1)", 0)
        driver.close()
    }

    private fun damage(): NSData {
        val content = data("This is not a database. ".repeat(1_000))
        write("paper-trader.db", content)
        return content
    }

    @OptIn(BetaInteropApi::class)
    private fun data(text: String): NSData =
        assertNotNull(NSString.create(string = text).dataUsingEncoding(NSUTF8StringEncoding))

    private fun write(
        path: String,
        content: NSData,
    ) {
        manager.createFileAtPath("$folder/$path", content, attributes = null)
    }

    private fun read(path: String): NSData =
        assertNotNull(NSData.dataWithContentsOfFile("$folder/$path"))

    private fun deleteFiles() {
        allowWriting(true)
        for (name in listOf("", "-wal", "-shm")) deleteFile("paper-trader.db$name")
        deleteFile("old-data")
    }

    private fun deleteFile(name: String) {
        manager.removeItemAtPath("$folder/$name", error = null)
    }
}
