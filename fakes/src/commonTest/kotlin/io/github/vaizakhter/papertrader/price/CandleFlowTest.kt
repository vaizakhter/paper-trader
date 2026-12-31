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
            val taken = mutableListOf<CandleUpdate>()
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

            val expected = listOf(update, update.copy(trades = 25_251), update)
            assertEquals(expected + update.copy(trades = 25_252), taken)
        }

    // 2.8: the buffer holds 64 updates. The first one is with the chart, so it does not wait.
    @Test
    fun `L-14 64 updates wait for a busy chart and none is lost`() =
        connectionTest {
            val taken = mutableListOf<Long>()
            val chartIsReady = CompletableDeferred<Unit>()
            test.backgroundScope.launch {
                livePrice.candles.collect {
                    taken += it.trades
                    chartIsReady.await()
                }
            }
            livePrice.enterForeground()
            val connection = nextOpened().connection
            connection.deliver(SocketEvent.Open)
            connection.deliverCandle(trades = 0)
            openedNow()
            assertEquals(listOf(0L), taken)

            for (trades in 1..64) connection.deliverCandle(trades)
            chartIsReady.complete(Unit)
            openedNow()

            assertEquals((0L..64L).toList(), taken)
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
