package io.github.vaizakhter.papertrader.storage

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours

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

    @Test
    fun `F-35 each Start fresh has its own folder`() =
        runTest {
            val phone = damagedPhone()
            startFreshAfterDamage(phone)
            phone.time += 1.hours
            damage(phone.database)

            startFreshAfterDamage(phone)

            assertEquals(
                2,
                phone.oldData
                    .listFiles()
                    .orEmpty()
                    .size,
            )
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
