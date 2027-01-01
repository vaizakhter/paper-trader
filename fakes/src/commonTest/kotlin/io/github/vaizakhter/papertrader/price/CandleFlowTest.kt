package io.github.vaizakhter.papertrader.price

import io.github.vaizakhter.papertrader.fakes.FakeConnection
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Satoshis
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class CandleFlowTest {
    // The values of `CANDLE`, read by the table in 2.8.
    private val update =
        CandleUpdate(
            interval = "15m",
            start = Instant.fromEpochMilliseconds(1_798_727_400_000),
            open = Price(5_077_397),
            high = Price(5_109_966),
            low = Price(5_075_000),
            close = Price(5_101_318),
            volume = Satoshis(13_671_896_000),
            trades = 25_250,
            finished = false,
        )

    private suspend fun FakeConnection.deliverCandle(trades: Int) =
        deliver(CANDLE.replace("25250", "$trades"))

    @Test
    fun `L-14 the chart gets every candle in order and also after a reconnect`() =
        connectionTest {
            val taken = mutableListOf<CandleEvent>()
            test.backgroundScope.launch { livePrice.candles.collect { taken += it } }
            livePrice.enterForeground()

            repeat(2) {
                val connection = nextOpened().connection
                connection.stayLive(Duration.ZERO)
                connection.deliver(CANDLE)
                connection.deliverCandle(trades = 25_251 + it)
                connection.deliver(SocketEvent.Closed)
            }
            openedNow()

            val trades = listOf(25_250L, 25_251L, 25_250L, 25_252L)
            val expected: List<CandleEvent> =
                trades.map { CandleEvent.Update(update.copy(trades = it)) }
            assertEquals(expected, taken)
        }

    // The first update is with the chart, so it does not wait. `null` is `Reload`.
    private fun takenByABusyChart(updates: Int): List<Long?> =
        connectionTest {
            val taken = mutableListOf<Long?>()
            val chartIsReady = CompletableDeferred<Unit>()
            test.backgroundScope.launch {
                livePrice.candles.collect {
                    taken +=
                        when (it) {
                            is CandleEvent.Update -> it.update.trades
                            CandleEvent.Reload -> null
                        }
                    chartIsReady.await()
                }
            }
            livePrice.enterForeground()
            val connection = nextOpened().connection
            connection.deliver(SocketEvent.Open)
            connection.deliverCandle(trades = 0)
            openedNow()

            for (trades in 1..updates) connection.deliverCandle(trades)
            chartIsReady.complete(Unit)
            openedNow()
            connection.deliverCandle(trades = 1_000)
            openedNow()
            taken
        }

    // 2.8: the buffer holds 64 updates.
    @Test
    fun `L-14 64 updates wait for a busy chart and none is lost`() =
        assertEquals((0L..64L).toList<Long?>() + 1_000L, takenByABusyChart(updates = 64))

    // L-14: the chart may get the waiting updates or not, but never one after a missing one.
    @Test
    fun `L-14 update 65 reloads the chart and later updates still arrive`() {
        for (updates in listOf(65, 200)) {
            val taken = takenByABusyChart(updates)

            val beforeReload = taken.takeWhile { it != null }
            assertTrue(null in taken, "$taken")
            assertEquals(beforeReload.indices.map { it.toLong() }, beforeReload)
            assertTrue(taken.size <= 1 + 64 + 1 + 1, "More than the buffer: $taken")
            assertEquals(1_000L, taken.last())
        }
    }

    // 2.8: the high is below the low.
    @Test
    fun `2_8 a broken candle reloads the chart and the price stays Live`() =
        connectionTest {
            val taken = mutableListOf<CandleEvent>()
            test.backgroundScope.launch { livePrice.candles.collect { taken += it } }
            livePrice.enterForeground()
            val connection = nextOpened().connection
            connection.stayLive(1.seconds)

            connection.deliver(CANDLE.replace("51099.66", "50749.99"))
            openedNow()

            assertEquals(listOf<CandleEvent>(CandleEvent.Reload), taken)
            assertEquals(PRICE, livePrice.takePrice())
        }

    // 2.8 and L-14: a broken chart never pauses trading.
    @Test
    fun `L-14 a chart that never reads does not hold up the price`() =
        connectionTest {
            test.backgroundScope.launch { livePrice.candles.collect { awaitCancellation() } }
            livePrice.enterForeground()
            val connection = nextOpened().connection
            connection.deliver(SocketEvent.Open)

            for (trades in 1..200) connection.deliverCandle(trades)
            connection.deliverTrade()

            assertNotNull(livePrice.takePrice())
            assertTrue(connection.deliver(CANDLE))
        }
}
