package io.github.vaizakhter.papertrader.storage

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import java.io.File
import java.sql.DriverManager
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

    val drivers: MutableList<TestDriver> = Collections.synchronizedList(mutableListOf())
    val threads: MutableSet<Thread> = Collections.synchronizedSet(mutableSetOf())

    val database: File
        get() = databaseFiles().single { !it.name.endsWith("-wal") && !it.name.endsWith("-shm") }

    val oldData = File(folder, "old-data")

    fun openDriver(file: File): TestDriver {
        threads += Thread.currentThread()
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

internal data class Cell(
    val table: String,
    val column: String,
    val value: Any?,
)

// The design names no tables or columns, so the tests find a value in all of them.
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
