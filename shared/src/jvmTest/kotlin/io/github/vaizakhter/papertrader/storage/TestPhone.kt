package io.github.vaizakhter.papertrader.storage

import app.cash.sqldelight.db.SqlDriver
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.sql.DriverManager
import java.sql.Statement
import java.util.Collections
import kotlin.time.Clock
import kotlin.time.Instant

internal class TestPhone(
    val folder: File,
) {
    var time = Instant.parse("2026-12-31T14:32:08Z")
    val clock =
        object : Clock {
            override fun now(): Instant = time
        }
    var dispatcher: CoroutineDispatcher = Dispatchers.IO

    var opensDatabase = true
    var diskIsFull = false
    var wrongSetting: Pair<String, String>? = null
    var stepsBeforeDiskFails = Int.MAX_VALUE
    var beforeEachStep: () -> Unit = {}
    var movesBeforeFailure = Int.MAX_VALUE
    var beforeEachMove: () -> Unit = {}
    var beforeOpen: () -> Unit = {}

    val drivers: MutableList<TestDriver> = Collections.synchronizedList(mutableListOf())
    val threads: MutableSet<Thread> = Collections.synchronizedSet(mutableSetOf())

    val database: File
        get() = databaseFiles().single { !it.name.endsWith("-wal") && !it.name.endsWith("-shm") }

    val oldData = File(folder, "old-data")

    fun openDriver(file: File): TestDriver {
        threads += Thread.currentThread()
        beforeOpen()
        check(opensDatabase) { "The database does not open in this test" }
        // Without a limit, code that opens again after each failure never ends.
        check(drivers.size < 100) { "The database was opened 100 times" }
        return TestDriver(file, this).also { drivers += it }
    }

    fun databaseFiles(): List<File> = folder.listFiles().orEmpty().filter { it.isFile }

    fun closeApp() {
        drivers.forEach { it.close() }
        drivers.clear()
    }

    fun killedNow(): TestPhone {
        val copy = File.createTempFile("killed", "", folder.parentFile).apply { delete() }
        folder.copyRecursively(copy)
        return TestPhone(copy)
    }

    fun keeps(content: ByteArray): Boolean =
        folder.walk().filter { it.isFile }.any { it.readBytes().contentEquals(content) }
}

internal class TestFiles(
    private val phone: TestPhone,
) : DatabaseFiles {
    override fun openDriver(): SqlDriver = phone.openDriver(File(phone.folder, "paper-trader.db"))

    override fun exists(path: String): Boolean {
        phone.threads += Thread.currentThread()
        return File(phone.folder, path).exists()
    }

    override fun size(path: String): Long {
        phone.threads += Thread.currentThread()
        return File(phone.folder, path).length()
    }

    override fun move(
        from: String,
        to: String,
    ) {
        phone.threads += Thread.currentThread()
        phone.beforeEachMove()
        if (phone.movesBeforeFailure-- <= 0) throw IOException("The move fails in this test")
        val target = File(phone.folder, to)
        target.parentFile.mkdirs()
        Files.move(File(phone.folder, from).toPath(), target.toPath())
    }
}

internal fun testLedger(phone: TestPhone): Ledger =
    SqlLedger(TestFiles(phone), phone.clock, phone.dispatcher)

internal fun <T> withDatabase(
    database: File,
    action: (Statement) -> T,
): T =
    DriverManager.getConnection("jdbc:sqlite:${database.path}").use { connection ->
        connection.createStatement().use(action)
    }

internal data class Cell(
    val table: String,
    val column: String,
    val value: Any?,
)

internal fun readCells(database: File): List<Cell> =
    DriverManager.getConnection("jdbc:sqlite:${database.path}").use { connection ->
        val tables =
            connection.createStatement().use { statement ->
                val names =
                    statement.executeQuery(
                        "SELECT name FROM sqlite_master WHERE type = 'table'",
                    )
                generateSequence { if (names.next()) names.getString(1) else null }.toList()
            }
        tables.flatMap { table ->
            connection.createStatement().use { statement ->
                val rows = statement.executeQuery("SELECT * FROM \"$table\"")
                val columns = (1..rows.metaData.columnCount).map { rows.metaData.getColumnName(it) }
                buildList {
                    while (rows.next()) {
                        columns.forEach { add(Cell(table, it, rows.getObject(it))) }
                    }
                }
            }
        }
    }

internal fun walletRows(database: File): List<List<Long?>> =
    withDatabase(database) {
        val rows = it.executeQuery("SELECT usd, btc, last_price, last_price_at FROM wallet")
        buildList {
            while (rows.next()) {
                add((1..4).map { column -> (rows.getObject(column) as Number?)?.toLong() })
            }
        }
    }
