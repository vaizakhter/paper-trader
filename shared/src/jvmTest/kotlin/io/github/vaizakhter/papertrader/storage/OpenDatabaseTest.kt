package io.github.vaizakhter.papertrader.storage

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import java.sql.SQLException
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

internal class OpenDatabaseTest : SavedDataTest() {
    @Test
    fun `B-3 the first open gives 10000 dollars and 0 BTC`() =
        runTest {
            val ledger = testLedger(newPhone())
            assertEquals(null, ledger.wallet.value)

            assertEquals(OpenResult.Ready, ledger.open())

            assertEquals(newUser, ledger.wallet.value)
        }

    @Test
    fun `B-8 a restart keeps the balances and adds no money`() =
        runTest {
            val phone = newPhone()
            testLedger(phone).open()
            phone.closeApp()
            val before = readCells(phone.database)

            repeat(3) {
                val ledger = testLedger(phone)
                assertEquals(OpenResult.Ready, ledger.open())
                assertEquals(newUser, ledger.wallet.value)
                phone.closeApp()
            }

            assertEquals(before, readCells(phone.database))
        }

    @Test
    fun `B-3 the app killed at any step of the first open still starts with 10000 dollars`() =
        runTest {
            val phone = newPhone()
            val killed = mutableListOf<TestPhone>()
            phone.beforeEachStep = { killed += phone.killedNow() }
            testLedger(phone).open()
            killed += phone.killedNow()
            phone.closeApp()
            val expected = readCells(phone.database)

            assertTrue(killed.size > 3, "Only ${killed.size} steps were seen")
            killed.forEachIndexed { step, image ->
                val ledger = testLedger(image)
                assertEquals(OpenResult.Ready, ledger.open(), "Killed at step $step")
                assertEquals(newUser, ledger.wallet.value, "Killed at step $step")
                image.closeApp()
                assertEquals(expected, readCells(image.database), "Killed at step $step")
            }
        }

    @Test
    fun `B-3 a disk that fails at any step of the first open gives CannotOpen and then a retry`() =
        runTest {
            var step = 0
            while (true) {
                val phone = newPhone()
                val ledger = testLedger(phone)
                phone.stepsBeforeDiskFails = step
                val result = ledger.open()
                if (phone.stepsBeforeDiskFails >= 0) break
                assertEquals(OpenResult.CannotOpen, result, "Failed at step $step")
                assertEquals(null, ledger.wallet.value, "Failed at step $step")

                phone.stepsBeforeDiskFails = Int.MAX_VALUE
                assertEquals(OpenResult.Ready, ledger.open(), "Retry after step $step")
                assertEquals(newUser, ledger.wallet.value, "Retry after step $step")
                phone.closeApp()
                step++
            }
            assertTrue(step > 3, "Only $step steps were seen")
        }

    @Test
    fun `X-12 a full disk at the first open gives CannotOpen and then a retry`() =
        runTest {
            val phone = newPhone()
            val ledger = testLedger(phone)
            phone.diskIsFull = true

            assertEquals(OpenResult.CannotOpen, ledger.open())
            assertEquals(null, ledger.wallet.value)

            phone.diskIsFull = false
            assertEquals(OpenResult.Ready, ledger.open())
            assertEquals(newUser, ledger.wallet.value)
        }

    @Test
    fun `F-38 many opens at the same moment give one set of balances`() =
        runTest {
            val phone = newPhone()
            val ledger = testLedger(phone)

            val results = List(20) { async(phone.dispatcher) { ledger.open() } }.awaitAll()

            assertEquals(List(20) { OpenResult.Ready }, results)
            assertEquals(newUser, ledger.wallet.value)
            phone.closeApp()
            assertEquals(listOf(listOf(1_000_000L, 0L, null, null)), walletRows(phone.database))
        }

    @Test
    fun `X-12 a file that is not a database is kept and stays closed`() =
        runTest {
            val phone = damagedPhone()

            assertCannotOpenAndKeeps(phone)
        }

    @Test
    fun `X-12 a file with damaged pages is kept and stays closed`() =
        runTest {
            val phone = phoneWithLastPrice()
            val content = phone.database.readBytes()
            // Page 1 holds the header and the list of tables. It stays, so SQLite still opens it.
            content.fill(-1, fromIndex = pageSize(content))
            phone.database.writeBytes(content)

            assertCannotOpenAndKeeps(phone)
        }

    @Test
    fun `X-12 Try again opens the data when the file is readable again`() =
        runTest {
            val phone = phoneWithLastPrice()
            val content = phone.database.readBytes()
            damage(phone.database)
            val ledger = testLedger(phone)
            assertEquals(OpenResult.CannotOpen, ledger.open())

            phone.database.writeBytes(content)

            assertEquals(OpenResult.Ready, ledger.open())
            assertEquals(newUser.copy(lastPrice = lastPrice), ledger.wallet.value)
        }

    @Test
    fun `X-12 a folder that cannot be written gives CannotOpen and then a retry`() =
        runTest {
            val phone = phoneWithLastPrice()
            val content = phone.database.readBytes()
            phone.database.setWritable(false)
            phone.folder.setWritable(false)
            val ledger = testLedger(phone)

            assertEquals(OpenResult.CannotOpen, ledger.open())
            assertEquals(null, ledger.wallet.value)
            assertContentEquals(content, phone.database.readBytes())

            phone.folder.setWritable(true)
            phone.database.setWritable(true)
            assertEquals(OpenResult.Ready, ledger.open())
            assertEquals(newUser.copy(lastPrice = lastPrice), ledger.wallet.value)
        }

    // SQLite answers 2 for synchronous=FULL and 1 for fullfsync=ON.
    @Test
    fun `F-39 the open database has the safe settings`() =
        runTest {
            val phone = newPhone()
            repeat(2) {
                testLedger(phone).open()

                val driver = phone.drivers.last()
                assertEquals("wal", driver.setting("journal_mode"))
                assertEquals("2", driver.setting("synchronous"))
                assertEquals("1", driver.setting("fullfsync"))
                phone.closeApp()
            }
        }

    @Test
    fun `F-39 a setting that reads back wrong gives CannotOpen`() =
        runTest {
            val wrongSettings =
                listOf(
                    "synchronous" to "NORMAL",
                    "synchronous" to "OFF",
                    "synchronous" to "EXTRA",
                ) +
                    listOf("fullfsync" to "OFF", "journal_mode" to "DELETE")
            for (wrong in wrongSettings) {
                val phone = phoneWithLastPrice()
                val ledger = testLedger(phone)
                phone.wrongSetting = wrong

                assertEquals(OpenResult.CannotOpen, ledger.open(), "$wrong")
                assertEquals(null, ledger.wallet.value, "$wrong")

                phone.wrongSetting = null
                assertEquals(OpenResult.Ready, ledger.open(), "After $wrong")
                assertEquals(newUser.copy(lastPrice = lastPrice), ledger.wallet.value)
                phone.closeApp()
            }
        }

    @Test
    fun `F-22 the wallet table refuses a balance of -1 or none and allows 0`() =
        runTest {
            val phone = newPhone()
            testLedger(phone).open()
            phone.closeApp()

            for (balance in listOf("usd = -1", "btc = -1", "usd = NULL", "btc = NULL")) {
                val error =
                    assertFailsWith<SQLException>(balance) {
                        withDatabase(phone.database) {
                            it.executeUpdate("UPDATE wallet SET $balance")
                        }
                    }
                assertContains(error.message.orEmpty(), "constraint", ignoreCase = true)
            }
            withDatabase(phone.database) {
                assertEquals(1, it.executeUpdate("UPDATE wallet SET usd = 0, btc = 0"))
            }
        }

    // The tables in design.md: one row in wallet, and version 2.
    @Test
    fun `B-3 the first open saves version 2 and one wallet with 10000 dollars`() =
        runTest {
            val phone = newPhone()
            testLedger(phone).open()
            phone.closeApp()

            withDatabase(phone.database) {
                assertEquals(2, it.executeQuery("PRAGMA user_version").getInt(1))
            }
            assertEquals(listOf(listOf(1_000_000L, 0L, null, null)), walletRows(phone.database))
        }

    @Test
    fun `X-12 a file from a newer version is not changed`() =
        runTest {
            val phone = phoneWithLastPrice()
            withDatabase(phone.database) { it.execute("PRAGMA user_version = 3") }

            assertCannotOpenAndKeeps(phone)
        }

    // Setting journal_mode=WAL (F-39) writes to the file, so the version has to be read first.
    @Test
    fun `X-12 a file from a newer version with another journal mode is not changed`() =
        runTest {
            val phone = phoneWithLastPrice()
            withDatabase(phone.database) {
                it.execute("PRAGMA journal_mode = DELETE")
                it.execute("PRAGMA user_version = 3")
            }

            assertCannotOpenAndKeeps(phone)
        }

    // SQLite opens such a file without an error and fails only at the first write.
    @Test
    fun `X-12 a read-only file is not changed and opens when it can be written again`() =
        runTest {
            val phone = phoneWithLastPrice()
            phone.database.setWritable(false)

            assertCannotOpenAndKeeps(phone)

            // SQLite gives the wal and shm files it makes the permissions of the main file.
            phone.databaseFiles().forEach { it.setWritable(true) }
            val ledger = testLedger(phone)
            assertEquals(OpenResult.Ready, ledger.open())
            assertEquals(newUser.copy(lastPrice = lastPrice), ledger.wallet.value)
        }

    private suspend fun assertCannotOpenAndKeeps(phone: TestPhone) {
        val content = phone.database.readBytes()
        val ledger = testLedger(phone)
        repeat(2) {
            assertEquals(OpenResult.CannotOpen, ledger.open())
            assertEquals(null, ledger.wallet.value)
        }
        phone.closeApp()
        assertContentEquals(content, phone.database.readBytes())
        assertFalse(phone.oldData.exists())
    }

    // Bytes 16 and 17 of the SQLite file format are the page size.
    private fun pageSize(content: ByteArray): Int =
        (content[16].toUByte().toInt() shl 8) + content[17].toUByte().toInt()
}
