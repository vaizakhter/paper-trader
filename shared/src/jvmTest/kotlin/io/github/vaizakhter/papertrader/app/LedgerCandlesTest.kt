package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.chart.SavedCandles
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Satoshis
import io.github.vaizakhter.papertrader.price.CandleUpdate
import io.github.vaizakhter.papertrader.storage.OpenResult
import io.github.vaizakhter.papertrader.storage.SavedDataTest
import io.github.vaizakhter.papertrader.storage.testLedger
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

internal class LedgerCandlesTest : SavedDataTest() {
    private val quarterHours =
        SavedCandles(
            fetchedAt = Instant.parse("2026-12-31T14:32:08.123Z"),
            candles =
                listOf(
                    CandleUpdate(
                        interval = "15m",
                        start = Instant.parse("2026-12-31T14:15:00Z"),
                        open = Price(5_077_397),
                        high = Price(5_109_966),
                        low = Price(5_075_000),
                        close = Price(5_101_318),
                        volume = Satoshis(13_671_896_000),
                        trades = 25_250,
                        finished = true,
                    ),
                    CandleUpdate(
                        interval = "15m",
                        start = Instant.parse("2026-12-31T14:30:00Z"),
                        open = Price(5_101_319),
                        high = Price(5_107_505),
                        low = Price(5_090_001),
                        close = Price(5_093_642),
                        volume = Satoshis(987_654_321),
                        trades = 1_807,
                        finished = false,
                    ),
                ),
        )
    private val hours =
        SavedCandles(
            fetchedAt = Instant.parse("2026-12-31T14:40:09.456Z"),
            candles =
                listOf(
                    CandleUpdate(
                        interval = "1h",
                        start = Instant.parse("2026-12-31T14:00:00Z"),
                        open = Price(5_060_002),
                        high = Price(5_120_003),
                        low = Price(5_050_004),
                        close = Price(5_093_705),
                        volume = Satoshis(54_321_098_765),
                        trades = 98_706,
                        finished = false,
                    ),
                ),
        )

    @Test
    fun `C_3 candles of two intervals come back exactly, also after a restart`() =
        runTest {
            val phone = newPhone()
            val ledger = testLedger(phone)
            assertEquals(OpenResult.Ready, ledger.open())
            val store = LedgerCandles(ledger)

            assertTrue(store.save("15m", quarterHours.candles, quarterHours.fetchedAt))
            assertTrue(store.save("1h", hours.candles, hours.fetchedAt))

            assertEquals(quarterHours, store.read("15m"))
            assertEquals(hours, store.read("1h"))
            phone.closeApp()
            val restarted = testLedger(phone)
            assertEquals(OpenResult.Ready, restarted.open())
            assertEquals(quarterHours, LedgerCandles(restarted).read("15m"))
            assertEquals(hours, LedgerCandles(restarted).read("1h"))
        }

    @Test
    fun `3_2 an interval with nothing saved gives null`() =
        runTest {
            val ledger = testLedger(newPhone())
            assertEquals(OpenResult.Ready, ledger.open())

            assertNull(LedgerCandles(ledger).read("15m"))
        }

    @Test
    fun `3_6 before the database opens, reading gives null and saving gives false`() =
        runTest {
            val store = LedgerCandles(testLedger(newPhone()))

            assertNull(store.read("15m"))
            assertFalse(store.save("15m", quarterHours.candles, quarterHours.fetchedAt))
        }
}
