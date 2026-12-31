package io.github.vaizakhter.papertrader.storage

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import co.touchlab.sqliter.DatabaseConfiguration
import co.touchlab.sqliter.JournalMode
import io.github.vaizakhter.papertrader.money.Cents
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Satoshis
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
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
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Clock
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
            createVersion2()
            val content = read("paper-trader.db")
            val ledger = newLedger()

            assertEquals(OpenResult.CannotOpen, ledger.open())

            assertEquals(null, ledger.wallet.value)
            closeApp()
            assertEquals(content, read("paper-trader.db"))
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

    private fun createVersion2() {
        val driver =
            NativeSqliteDriver(
                DatabaseConfiguration(
                    name = "paper-trader.db",
                    version = 2,
                    create = { it.rawExecSql("CREATE TABLE newer (id INTEGER)") },
                    journalMode = JournalMode.DELETE,
                    extendedConfig = DatabaseConfiguration.Extended(basePath = folder),
                ),
            )
        driver.execute(null, "INSERT INTO newer VALUES (1)", 0)
        driver.close()
    }

    @OptIn(BetaInteropApi::class)
    private fun damage(): NSData {
        val text = NSString.create(string = "This is not a database. ".repeat(1_000))
        val content = assertNotNull(text.dataUsingEncoding(NSUTF8StringEncoding))
        manager.createFileAtPath("$folder/paper-trader.db", content, attributes = null)
        return content
    }

    private fun read(path: String): NSData =
        assertNotNull(NSData.dataWithContentsOfFile("$folder/$path"))

    private fun deleteFiles() {
        for (name in listOf("", "-wal", "-shm")) deleteFile("paper-trader.db$name")
        deleteFile("old-data")
    }

    private fun deleteFile(name: String) {
        manager.removeItemAtPath("$folder/$name", error = null)
    }
}
