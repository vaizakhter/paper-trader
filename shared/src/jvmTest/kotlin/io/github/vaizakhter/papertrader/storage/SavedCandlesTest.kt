package io.github.vaizakhter.papertrader.storage

import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Satoshis
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

internal class SavedCandlesTest : SavedDataTest() {
    private val interval = "15m"
    private val otherInterval = "1h"
    private val fetchedAt = Instant.parse("2026-12-31T14:32:08.123Z")
    private val laterAt = Instant.parse("2026-12-31T14:47:08.456Z")
    private val firstStart = Instant.parse("2026-12-31T14:30:00Z")

    private fun candle(
        index: Int,
        shift: Long = 0,
    ) = SavedCandle(
        start = firstStart + (index * 15).minutes,
        open = Price(5_077_397 + shift + index),
        high = Price(5_109_966 + shift + index),
        low = Price(5_075_000 + shift + index),
        close = Price(5_101_318 + shift + index),
        volume = Satoshis(13_671_896_000 + shift + index),
        trades = 25_250L + shift + index,
        finished = true,
    )

    private fun candles(
        count: Int = 3,
        shift: Long = 0,
    ): List<SavedCandle> =
        List(count) { index -> candle(index, shift).copy(finished = index < count - 1) }

    private suspend fun phoneWithCandles(): TestPhone {
        val phone = newPhone()
        val ledger = testLedger(phone)
        assertEquals(OpenResult.Ready, ledger.open())
        assertTrue(ledger.saveCandles(interval, candles(), fetchedAt))
        assertTrue(ledger.saveCandles(otherInterval, candles(2, shift = 500_000), fetchedAt))
        phone.closeApp()
        return phone
    }

    @Test
    fun `C_3 300 candles and their fetch time survive a restart`() =
        runTest {
            val phone = newPhone()
            val ledger = testLedger(phone)
            ledger.open()
            val saved = candles(300)

            assertTrue(ledger.saveCandles(interval, saved, fetchedAt))

            assertEquals(SavedCandleSet(fetchedAt, saved), ledger.readCandles(interval))
            phone.closeApp()
            val restarted = testLedger(phone)
            assertEquals(OpenResult.Ready, restarted.open())
            assertEquals(SavedCandleSet(fetchedAt, saved), restarted.readCandles(interval))
        }

    @Test
    fun `C_3 a second save replaces one interval together and leaves the other`() =
        runTest {
            val phone = newPhone()
            val ledger = testLedger(phone)
            ledger.open()
            val replacement =
                listOf(
                    candle(0, shift = 1_000_000),
                    candle(2, shift = 1_000_000),
                )
            assertTrue(ledger.saveCandles(interval, candles(), fetchedAt))
            assertTrue(ledger.saveCandles(otherInterval, candles(2, shift = 500_000), fetchedAt))

            assertTrue(ledger.saveCandles(interval, replacement, laterAt))

            assertEquals(SavedCandleSet(laterAt, replacement), ledger.readCandles(interval))
            assertEquals(
                SavedCandleSet(fetchedAt, candles(2, shift = 500_000)),
                ledger.readCandles(otherInterval),
            )
            phone.closeApp()
            val restarted = testLedger(phone)
            restarted.open()
            assertEquals(SavedCandleSet(laterAt, replacement), restarted.readCandles(interval))
            assertEquals(
                SavedCandleSet(fetchedAt, candles(2, shift = 500_000)),
                restarted.readCandles(otherInterval),
            )
        }

    // The tables in design.md: whole cents and satoshis, whole numbers and UTC milliseconds.
    @Test
    fun `C_3 the candle table holds cents, satoshis, whole numbers and milliseconds`() =
        runTest {
            val phone = newPhone()
            val ledger = testLedger(phone)
            ledger.open()
            val sample =
                SavedCandle(
                    start = Instant.parse("2026-12-31T14:30:00Z"),
                    open = Price(5_077_397),
                    high = Price(5_109_966),
                    low = Price(5_075_000),
                    close = Price(5_101_318),
                    volume = Satoshis(13_671_896_000),
                    trades = 25_250,
                    finished = false,
                )

            assertTrue(ledger.saveCandles(interval, listOf(sample), fetchedAt))
            phone.closeApp()

            assertEquals(
                setOf(
                    "interval",
                    "start",
                    "open",
                    "high",
                    "low",
                    "close",
                    "volume",
                    "trades",
                    "finished",
                    "fetched_at",
                ),
                candleColumns(phone.database).toSet(),
            )
            assertEquals(
                listOf(
                    listOf<Any?>(
                        "15m",
                        1_798_727_400_000L,
                        5_077_397L,
                        5_109_966L,
                        5_075_000L,
                        5_101_318L,
                        13_671_896_000L,
                        25_250L,
                        0L,
                        1_798_727_528_123L,
                    ),
                ),
                candleRows(phone.database),
            )
        }

    @Test
    fun `C_3 a save that fails at any step keeps the old set and the next save works`() =
        runTest {
            var step = 0
            while (true) {
                val phone = phoneWithCandles()
                val before = readCells(phone.database)
                val ledger = testLedger(phone)
                ledger.open()
                phone.stepsBeforeDiskFails = step
                val saved = ledger.saveCandles(interval, candles(shift = 1_000_000), laterAt)
                if (phone.stepsBeforeDiskFails >= 0) break
                assertFalse(saved, "Failed at step $step")
                phone.stepsBeforeDiskFails = Int.MAX_VALUE
                assertEquals(
                    SavedCandleSet(fetchedAt, candles()),
                    ledger.readCandles(interval),
                    "Failed at step $step",
                )
                assertEquals(
                    SavedCandleSet(fetchedAt, candles(2, shift = 500_000)),
                    ledger.readCandles(otherInterval),
                    "Failed at step $step",
                )
                val killed = phone.killedNow()
                testLedger(killed).open()
                killed.closeApp()
                assertEquals(before, readCells(killed.database), "Failed at step $step")

                assertTrue(
                    ledger.saveCandles(interval, candles(shift = 1_000_000), laterAt),
                    "Next save after step $step",
                )
                assertEquals(
                    SavedCandleSet(laterAt, candles(shift = 1_000_000)),
                    ledger.readCandles(interval),
                )
                phone.closeApp()
                val restarted = testLedger(phone)
                restarted.open()
                assertEquals(
                    SavedCandleSet(laterAt, candles(shift = 1_000_000)),
                    restarted.readCandles(interval),
                    "Restart after step $step",
                )
                phone.closeApp()
                step++
            }
            assertTrue(step > 0, "No step failed")
        }

    @Test
    fun `C_3 saving and reading candles leaves the wallet and last price alone`() =
        runTest {
            val phone = phoneWithLastPrice()
            val ledger = testLedger(phone)
            assertEquals(OpenResult.Ready, ledger.open())
            val wallet = newUser.copy(lastPrice = lastPrice)
            val walletsBefore = walletRows(phone.database)
            assertEquals(wallet, ledger.wallet.value)

            assertTrue(ledger.saveCandles(interval, candles(), fetchedAt))
            assertEquals(SavedCandleSet(fetchedAt, candles()), ledger.readCandles(interval))

            assertEquals(wallet, ledger.wallet.value)
            assertEquals(walletsBefore, walletRows(phone.database))
            phone.closeApp()
            val restarted = testLedger(phone)
            restarted.open()
            assertEquals(wallet, restarted.wallet.value)
            assertEquals(walletsBefore, walletRows(phone.database))
        }

    @Test
    fun `3_6 a candle set with a different fetch time on one row is read as nothing saved`() =
        runTest {
            val phone = phoneWithCandles()
            withDatabase(phone.database) {
                it.executeUpdate(
                    "UPDATE candle SET fetched_at = fetched_at + 1 " +
                        "WHERE interval = '15m' AND start = 1798727400000",
                )
            }
            val ledger = testLedger(phone)

            assertEquals(OpenResult.Ready, ledger.open())
            assertEquals(null, ledger.readCandles(interval))
        }

    @Test
    fun `3_6 a dropped candle table is read as nothing saved`() =
        runTest {
            val phone = phoneWithCandles()
            withDatabase(phone.database) { it.execute("DROP TABLE candle") }
            val ledger = testLedger(phone)

            assertEquals(OpenResult.Ready, ledger.open())
            assertEquals(null, ledger.readCandles(interval))
        }

    @Test
    fun `3_6 reading candles while the database is closed gives nothing saved`() =
        runTest {
            val unopened = testLedger(newPhone())
            assertEquals(null, unopened.readCandles(interval))

            val phone = phoneWithCandles()
            val ledger = testLedger(phone)
            assertEquals(OpenResult.Ready, ledger.open())
            phone.closeApp()

            assertEquals(null, ledger.readCandles(interval))
        }

    @Test
    fun `3_6 an interval without saved candles is read as nothing saved`() =
        runTest {
            val emptyPhone = newPhone()
            val empty = testLedger(emptyPhone)
            empty.open()
            assertEquals(null, empty.readCandles(interval))

            val phone = phoneWithCandles()
            val ledger = testLedger(phone)
            ledger.open()
            assertEquals(null, ledger.readCandles("4h"))
        }

    @Test
    fun `C_3 a version 1 file gains the candle table and keeps its wallet`() =
        runTest {
            val phone = phoneWithLastPrice()
            withDatabase(phone.database) {
                it.execute("DROP TABLE candle")
                it.execute("PRAGMA user_version = 1")
            }

            val ledger = testLedger(phone)
            assertEquals(OpenResult.Ready, ledger.open())

            assertEquals(newUser.copy(lastPrice = lastPrice), ledger.wallet.value)
            assertEquals(null, ledger.readCandles(interval))
            assertTrue(ledger.saveCandles(interval, candles(), laterAt))
            assertEquals(SavedCandleSet(laterAt, candles()), ledger.readCandles(interval))
            phone.closeApp()
            assertEquals(2, userVersion(phone.database))
            val restarted = testLedger(phone)
            assertEquals(OpenResult.Ready, restarted.open())
            assertEquals(newUser.copy(lastPrice = lastPrice), restarted.wallet.value)
            assertEquals(SavedCandleSet(laterAt, candles()), restarted.readCandles(interval))
        }

    @Test
    fun `X_12 candles are not saved in a file from a newer version`() =
        runTest {
            val phone = phoneWithCandles()
            withDatabase(phone.database) { it.execute("PRAGMA user_version = 3") }
            val content = phone.database.readBytes()
            val ledger = testLedger(phone)
            assertEquals(OpenResult.CannotOpen, ledger.open())

            assertFalse(ledger.saveCandles(interval, candles(shift = 1_000_000), laterAt))
            assertEquals(null, ledger.readCandles(interval))

            phone.closeApp()
            assertContentEquals(content, phone.database.readBytes())
        }

    private fun candleColumns(database: File): List<String> =
        withDatabase(database) {
            val rows = it.executeQuery("PRAGMA table_info(candle)")
            buildList { while (rows.next()) add(rows.getString("name")) }
        }

    private fun candleRows(database: File): List<List<Any?>> =
        withDatabase(database) {
            val rows =
                it.executeQuery(
                    "SELECT interval, start, open, high, low, close, volume, trades, " +
                        "finished, fetched_at FROM candle ORDER BY interval, start",
                )
            buildList {
                while (rows.next()) {
                    add(
                        listOf<Any?>(
                            rows.getString(1),
                            rows.getLong(2),
                            rows.getLong(3),
                            rows.getLong(4),
                            rows.getLong(5),
                            rows.getLong(6),
                            rows.getLong(7),
                            rows.getLong(8),
                            rows.getLong(9),
                            rows.getLong(10),
                        ),
                    )
                }
            }
        }

    private fun userVersion(database: File): Int =
        withDatabase(database) { it.executeQuery("PRAGMA user_version").getInt(1) }
}
