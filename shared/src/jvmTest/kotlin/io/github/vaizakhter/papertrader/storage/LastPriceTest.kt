package io.github.vaizakhter.papertrader.storage

import io.github.vaizakhter.papertrader.money.Price
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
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
