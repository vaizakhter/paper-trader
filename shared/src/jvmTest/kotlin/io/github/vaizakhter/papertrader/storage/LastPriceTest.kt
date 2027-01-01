package io.github.vaizakhter.papertrader.storage

import io.github.vaizakhter.papertrader.money.Price
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

internal class LastPriceTest : SavedDataTest() {
    private val newer = LastPrice(Price(100_000_000), lastPrice.at + 5.seconds)

    @Test
    fun `B-8 the last price and its time survive a restart`() =
        runTest {
            val phone = newPhone()
            val ledger = testLedger(phone)
            ledger.open()

            ledger.saveLastPrice(lastPrice)

            assertEquals(newUser.copy(lastPrice = lastPrice), ledger.wallet.value)
            phone.closeApp()
            val restarted = testLedger(phone)
            restarted.open()
            assertEquals(newUser.copy(lastPrice = lastPrice), restarted.wallet.value)
        }

    @Test
    fun `F-25 a newer price replaces the last one and is the only one saved`() =
        runTest {
            val phone = phoneWithLastPrice()
            val before = readCells(phone.database).size
            val ledger = testLedger(phone)
            ledger.open()

            ledger.saveLastPrice(newer)

            assertEquals(newUser.copy(lastPrice = newer), ledger.wallet.value)
            phone.closeApp()
            assertEquals(before, readCells(phone.database).size)
        }

    @Test
    fun `F-25 the app killed while the last price is saved keeps the old or the new one`() =
        runTest {
            val phone = phoneWithLastPrice()
            val ledger = testLedger(phone)
            ledger.open()
            val killed = mutableListOf<TestPhone>()
            phone.beforeEachStep = { killed += phone.killedNow() }
            ledger.saveLastPrice(newer)
            val after = phone.killedNow()

            assertTrue(killed.isNotEmpty())
            for (image in killed) {
                val restarted = testLedger(image)
                assertEquals(OpenResult.Ready, restarted.open())
                assertContains(
                    listOf(lastPrice, newer).map { newUser.copy(lastPrice = it) },
                    restarted.wallet.value,
                )
            }
            val restarted = testLedger(after)
            restarted.open()
            assertEquals(newUser.copy(lastPrice = newer), restarted.wallet.value)
        }

    @Test
    fun `F-25 a save that fails at any step keeps the last price and the next one is saved`() =
        runTest {
            var step = 0
            while (true) {
                val phone = phoneWithLastPrice()
                val before = readCells(phone.database)
                val ledger = testLedger(phone)
                ledger.open()
                phone.stepsBeforeDiskFails = step
                val saved = ledger.saveLastPrice(newer)
                if (phone.stepsBeforeDiskFails >= 0) break
                assertFalse(saved, "Failed at step $step")
                assertEquals(newUser.copy(lastPrice = lastPrice), ledger.wallet.value)
                phone.stepsBeforeDiskFails = Int.MAX_VALUE
                val killed = phone.killedNow()
                testLedger(killed).open()
                killed.closeApp()
                assertEquals(before, readCells(killed.database), "Failed at step $step")

                assertTrue(ledger.saveLastPrice(newer), "Next save after step $step")
                assertEquals(newUser.copy(lastPrice = newer), ledger.wallet.value)
                phone.closeApp()
                val restarted = testLedger(phone)
                restarted.open()
                assertEquals(newUser.copy(lastPrice = newer), restarted.wallet.value)
                phone.closeApp()
                step++
            }
            assertTrue(step > 0, "No step failed")
        }

    @Test
    fun `F-25 a price is not saved in a file from a newer version`() =
        runTest {
            val phone = phoneWithLastPrice()
            withDatabase(phone.database) { it.execute("PRAGMA user_version = 3") }
            val content = phone.database.readBytes()
            val ledger = testLedger(phone)
            assertEquals(OpenResult.CannotOpen, ledger.open())

            assertFalse(ledger.saveLastPrice(newer))

            assertEquals(null, ledger.wallet.value)
            phone.closeApp()
            assertContentEquals(content, phone.database.readBytes())
        }

    // Whole cents and UTC milliseconds, as the tables in design.md say.
    @Test
    fun `F-25 the wallet table holds the last price in cents and its time in milliseconds`() =
        runTest {
            val phone = phoneWithLastPrice()

            assertEquals(
                listOf(listOf(1_000_000L, 0L, 5_107_505L, 1_798_727_528_123L)),
                walletRows(phone.database),
            )
        }

    @Test
    fun `B-8 a last price written directly is read at the next open`() =
        runTest {
            val phone = newPhone()
            testLedger(phone).open()
            phone.closeApp()
            withDatabase(phone.database) {
                it.executeUpdate(
                    "UPDATE wallet SET last_price = 5107505, last_price_at = 1798727528123",
                )
            }
            val ledger = testLedger(phone)

            ledger.open()

            assertEquals(newUser.copy(lastPrice = lastPrice), ledger.wallet.value)
        }

    @Test
    fun `F-38 saves from many threads run one after another`() =
        runTest {
            val phone = newPhone()
            val ledger = testLedger(phone)
            ledger.open()

            withContext(phone.dispatcher) {
                repeat(200) {
                    launch { ledger.saveLastPrice(LastPrice(Price(1L + it), lastPrice.at)) }
                }
            }

            assertEquals(0, phone.drivers.sumOf { it.overlaps })
            phone.closeApp()
            val restarted = testLedger(phone)
            restarted.open()
            assertEquals(ledger.wallet.value, restarted.wallet.value)
        }

    @Test
    fun `F-37 the database is used only on its own thread`() =
        runTest {
            val phone = damagedPhone()
            phone.threads.clear()
            val databaseThreads = mutableSetOf<Thread>()
            val executor =
                Executors.newSingleThreadExecutor { task ->
                    Thread(task).also { databaseThreads += it }
                }
            executor.asCoroutineDispatcher().use {
                phone.dispatcher = it
                val ledger = testLedger(phone)
                ledger.open()
                ledger.startFresh()
                ledger.saveLastPrice(lastPrice)
            }

            assertEquals(databaseThreads.toSet(), phone.threads.toSet())
        }
}
