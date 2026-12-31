package io.github.vaizakhter.papertrader.storage

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds

internal class StartFreshTest : SavedDataTest() {
    @Test
    fun `F-35 Start fresh moves the damaged file and starts a new user`() =
        runTest {
            val phone = damagedPhone()
            val old = phone.database
            val content = old.readBytes()
            val ledger = testLedger(phone)
            assertEquals(OpenResult.CannotOpen, ledger.open())

            assertEquals(OpenResult.Ready, ledger.startFresh())

            assertEquals(newUser, ledger.wallet.value)
            val set =
                phone.oldData
                    .listFiles()
                    .orEmpty()
                    .single()
            assertContentEquals(content, File(set, old.name).readBytes())
        }

    @Test
    fun `B-8 the new database after Start fresh survives a restart`() =
        runTest {
            val phone = damagedPhone()
            val ledger = testLedger(phone)
            ledger.open()
            ledger.startFresh()
            ledger.saveLastPrice(lastPrice)
            phone.closeApp()

            val restarted = testLedger(phone)

            assertEquals(OpenResult.Ready, restarted.open())
            assertEquals(newUser.copy(lastPrice = lastPrice), restarted.wallet.value)
        }

    @Test
    fun `F-35 the main, wal and shm files move together`() =
        runTest {
            val phone = killedPhoneWithWal()
            val contents = phone.databaseFiles().associate { it.name to it.readBytes() }
            val main = phone.database.name
            assertEquals(setOf(main, "$main-wal", "$main-shm"), contents.keys)
            phone.opensDatabase = false
            val ledger = testLedger(phone)
            assertEquals(OpenResult.CannotOpen, ledger.open())
            phone.opensDatabase = true

            assertEquals(OpenResult.Ready, ledger.startFresh())

            val set =
                phone.oldData
                    .listFiles()
                    .orEmpty()
                    .single()
            assertEquals(contents.keys, set.list().orEmpty().toSet())
            for ((name, content) in contents) {
                assertContentEquals(content, File(set, name).readBytes(), name)
            }
            assertEquals(newUser, ledger.wallet.value)
        }

    @Test
    fun `F-35 the newest saved data can be read from the moved files`() =
        runTest {
            val phone = killedPhoneWithWal()
            val main = phone.database.name
            val ledger = failedByASetting(phone)

            assertEquals(OpenResult.Ready, ledger.startFresh())

            val set =
                phone.oldData
                    .listFiles()
                    .orEmpty()
                    .single()
            val cells = readCells(File(set, main))
            assertTrue(cells.any { (it.value as? Number)?.toLong() == lastPrice.price.cents })
        }

    @Test
    fun `F-35 the database is closed before its files move`() =
        runTest {
            val phone = phoneWithLastPrice()
            val ledger = failedByASetting(phone)
            val opened = phone.drivers.toList()

            ledger.startFresh()

            assertTrue(opened.isNotEmpty())
            assertEquals(opened.map { true }, opened.map { it.closedInPlace })
        }

    // After ReadFailed (SM-1) the ledger can still have the database open.
    @Test
    fun `F-35 a database that is still open is closed before its files move`() =
        runTest {
            val phone = phoneWithLastPrice()
            val ledger = testLedger(phone)
            assertEquals(OpenResult.Ready, ledger.open())
            val opened = phone.drivers.toList()

            assertEquals(OpenResult.Ready, ledger.startFresh())

            assertEquals(opened.map { true }, opened.map { it.closedInPlace })
            assertEquals(newUser, ledger.wallet.value)
        }

    @Test
    fun `F-35 a database that was open shows no balances when its files cannot move`() =
        runTest {
            val phone = phoneWithLastPrice()
            val ledger = testLedger(phone)
            assertEquals(OpenResult.Ready, ledger.open())
            phone.movesBeforeFailure = 0

            assertEquals(OpenResult.CannotOpen, ledger.startFresh())

            assertEquals(null, ledger.wallet.value)
        }

    @Test
    fun `F-27 nothing is lost when the old files cannot move`() =
        runTest {
            val phone = phoneWithLastPrice()
            val ledger = failedByASetting(phone)
            // A file with the name of the folder makes every move fail.
            phone.oldData.writeText("")

            assertEquals(OpenResult.CannotOpen, ledger.startFresh())
            assertEquals(null, ledger.wallet.value)

            phone.oldData.delete()
            assertEquals(OpenResult.Ready, ledger.open())
            assertEquals(newUser.copy(lastPrice = lastPrice), ledger.wallet.value)
        }

    @Test
    fun `F-35 a full disk after the move keeps the old files and allows a retry`() =
        runTest {
            val phone = damagedPhone()
            val content = phone.database.readBytes()
            val ledger = testLedger(phone)
            ledger.open()
            phone.diskIsFull = true

            assertEquals(OpenResult.CannotOpen, ledger.startFresh())
            assertEquals(null, ledger.wallet.value)
            assertTrue(phone.keeps(content))

            phone.diskIsFull = false
            assertEquals(OpenResult.Ready, ledger.open())
            assertEquals(newUser, ledger.wallet.value)
            assertTrue(phone.keeps(content))
        }

    @Test
    fun `F-35 the app killed while the new database starts opens as a new user`() =
        runTest {
            val phone = damagedPhone()
            val content = phone.database.readBytes()
            val ledger = testLedger(phone)
            ledger.open()
            val killed = mutableListOf<TestPhone>()
            phone.beforeEachStep = { killed += phone.killedNow() }
            ledger.startFresh()
            killed += phone.killedNow()

            assertTrue(killed.size > 3, "Only ${killed.size} steps were seen")
            killed.forEachIndexed { step, image ->
                val restarted = testLedger(image)
                assertEquals(OpenResult.Ready, restarted.open(), "Killed at step $step")
                assertEquals(newUser, restarted.wallet.value, "Killed at step $step")
                image.closeApp()
                assertTrue(image.keeps(content), "Killed at step $step")
            }
        }

    // F-35 gives the form 2026-12-31T14-32-08Z and the endings -2 and -3.
    @Test
    fun `F-35 the folder has the UTC time, and -2 and -3 in the same second`() =
        runTest {
            val phone = damagedPhone()
            val names = mutableListOf<String>()
            val contents = mutableListOf<ByteArray>()
            for (wait in listOf(0.milliseconds, 999.milliseconds, 0.milliseconds, 1.hours)) {
                phone.time += wait
                phone.database.writeText("Damaged, number ${names.size}. ".repeat(1_000))
                contents += phone.database.readBytes()
                startFreshAfterDamage(phone)
                names += phone.oldFolders().single { it !in names }
            }

            val second = "2026-12-31T14-32-08Z"
            assertEquals(listOf(second, "$second-2", "$second-3", "2026-12-31T15-32-08Z"), names)
            names.zip(contents).forEach { (name, content) ->
                val old = File(phone.oldData, "$name/paper-trader.db")
                assertContentEquals(content, old.readBytes(), name)
            }
        }

    @Test
    fun `F-35 Start fresh without any file starts a new user`() =
        runTest {
            val phone = newPhone()
            phone.opensDatabase = false
            val ledger = testLedger(phone)
            assertEquals(OpenResult.CannotOpen, ledger.open())
            phone.opensDatabase = true

            assertEquals(OpenResult.Ready, ledger.startFresh())

            assertEquals(newUser, ledger.wallet.value)
        }

    @Test
    fun `F-35 the app killed at any move finishes it at the next opening`() =
        runTest {
            val phone = killedPhoneWithWal()
            val contents = contentsOf(phone)
            val ledger = failedByOpening(phone)
            val killed = mutableListOf<TestPhone>()
            phone.beforeEachMove = { killed += phone.killedNow() }
            assertEquals(OpenResult.Ready, ledger.startFresh())

            // Three files, and then the rename of the folder.
            assertEquals(4, killed.size)
            // Before the first move, nothing shows that Start fresh began (decision 6).
            val untouched = testLedger(killed.first())
            assertEquals(OpenResult.Ready, untouched.open())
            assertEquals(newUser.copy(lastPrice = lastPrice), untouched.wallet.value)
            killed.drop(1).forEachIndexed { index, image ->
                val moved = "Killed after ${index + 1} moves"
                assertMoveIsUnfinished(image, moved)
                image.beforeOpen = { assertMoveIsFinished(image, moved) }
                val restarted = testLedger(image)
                assertEquals(OpenResult.Ready, restarted.open(), moved)
                assertEquals(newUser, restarted.wallet.value, moved)
                assertOldFilesTogether(image, contents, moved)
            }
        }

    @Test
    fun `F-35 a move that fails is finished by Try again, Start fresh or a restart`() =
        runTest {
            val waysBack =
                mapOf<String, suspend (Ledger, TestPhone) -> OpenResult>(
                    "Try again" to { ledger, _ -> ledger.open() },
                    "Start fresh" to { ledger, _ -> ledger.startFresh() },
                    "Restart" to { _, phone -> testLedger(phone).open() },
                )
            for (moves in 1..3) {
                for ((name, goBack) in waysBack) {
                    val case = "$name after $moves moves"
                    val phone = killedPhoneWithWal()
                    val contents = contentsOf(phone)
                    val ledger = failedByOpening(phone)
                    phone.movesBeforeFailure = moves

                    assertEquals(OpenResult.CannotOpen, ledger.startFresh(), case)
                    assertEquals(null, ledger.wallet.value, case)
                    assertMoveIsUnfinished(phone, case)

                    phone.movesBeforeFailure = Int.MAX_VALUE
                    assertEquals(OpenResult.Ready, goBack(ledger, phone), case)
                    assertOldFilesTogether(phone, contents, case)
                    phone.closeApp()
                    val restarted = testLedger(phone)
                    restarted.open()
                    assertEquals(newUser, restarted.wallet.value, case)
                }
            }
        }

    @Test
    fun `F-35 nothing new is created while the move still cannot finish`() =
        runTest {
            for (moves in 1..3) {
                val phone = killedPhoneWithWal()
                val contents = contentsOf(phone)
                val ledger = failedByOpening(phone)
                phone.movesBeforeFailure = moves
                ledger.startFresh()
                val left = phone.databaseFiles().map { it.name }.toSet()
                phone.movesBeforeFailure = 0

                assertEquals(OpenResult.CannotOpen, ledger.open(), "After $moves moves")

                assertEquals(null, ledger.wallet.value)
                assertEquals(left, phone.databaseFiles().map { it.name }.toSet())
                phone.movesBeforeFailure = Int.MAX_VALUE
                assertEquals(OpenResult.Ready, ledger.open(), "After $moves moves")
                assertOldFilesTogether(phone, contents, "After $moves moves")
            }
        }

    @Test
    fun `F-27 two Start fresh at the same time of the clock keep both old files`() =
        runTest {
            val phone = damagedPhone()
            val first = phone.database.readBytes()
            startFreshAfterDamage(phone)
            val second = "Damaged in another way. ".repeat(1_000).toByteArray()
            phone.database.writeBytes(second)

            startFreshAfterDamage(phone)

            assertTrue(phone.keeps(first))
            assertTrue(phone.keeps(second))
        }

    @Test
    fun `F-38 two Start fresh at the same moment lose nothing and add no money`() =
        runTest {
            val phone = damagedPhone()
            val content = phone.database.readBytes()
            val ledger = testLedger(phone)
            ledger.open()

            List(2) { async(phone.dispatcher) { ledger.startFresh() } }.awaitAll()

            assertTrue(phone.keeps(content))
            assertEquals(newUser, ledger.wallet.value)
        }

    private fun TestPhone.oldFolders(): List<String> = oldData.list().orEmpty().toList()

    private fun contentsOf(phone: TestPhone): Map<String, ByteArray> {
        val contents = phone.databaseFiles().associate { it.name to it.readBytes() }
        val names = setOf("paper-trader.db", "paper-trader.db-wal", "paper-trader.db-shm")
        assertEquals(names, contents.keys)
        return contents
    }

    private fun assertMoveIsUnfinished(
        phone: TestPhone,
        case: String,
    ) = assertEquals(listOf("unfinished"), phone.oldFolders(), case)

    private fun assertMoveIsFinished(
        phone: TestPhone,
        case: String,
    ) {
        assertEquals(emptyList(), phone.databaseFiles(), case)
        assertFalse("unfinished" in phone.oldFolders(), case)
    }

    private fun assertOldFilesTogether(
        phone: TestPhone,
        contents: Map<String, ByteArray>,
        case: String,
    ) {
        assertEquals(listOf("2026-12-31T14-32-08Z"), phone.oldFolders(), case)
        val folder = File(phone.oldData, "2026-12-31T14-32-08Z")
        assertEquals(contents.keys, folder.list().orEmpty().toSet(), case)
        for ((name, content) in contents) {
            assertContentEquals(content, File(folder, name).readBytes(), "$case: $name")
        }
        val saved = walletRows(File(folder, "paper-trader.db")).single()
        assertEquals(lastPrice.price.cents, saved[2], case)
    }

    private suspend fun failedByOpening(phone: TestPhone): Ledger {
        val ledger = testLedger(phone)
        phone.opensDatabase = false
        assertEquals(OpenResult.CannotOpen, ledger.open())
        phone.opensDatabase = true
        return ledger
    }

    private suspend fun startFreshAfterDamage(phone: TestPhone) {
        val ledger = testLedger(phone)
        assertEquals(OpenResult.CannotOpen, ledger.open())
        ledger.startFresh()
        phone.closeApp()
    }

    private suspend fun failedByASetting(phone: TestPhone): Ledger {
        val ledger = testLedger(phone)
        phone.wrongSetting = "synchronous" to "NORMAL"
        assertEquals(OpenResult.CannotOpen, ledger.open())
        phone.wrongSetting = null
        return ledger
    }

    // A clean close empties the wal file, so only a killed app leaves one behind.
    private suspend fun killedPhoneWithWal(): TestPhone {
        val phone = newPhone()
        val ledger = testLedger(phone)
        ledger.open()
        ledger.saveLastPrice(lastPrice)
        return phone.killedNow().also { phone.closeApp() }
    }
}
