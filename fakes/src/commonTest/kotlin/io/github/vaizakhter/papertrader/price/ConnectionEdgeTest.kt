package io.github.vaizakhter.papertrader.price

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class ConnectionEdgeTest {
    // 2.2: Connecting ends after 10 s, so several tries pass while the old connection closes.
    @Test
    fun `L-15 a connection that needs a minute to close still closes before the next one opens`() =
        connectionTest {
            livePrice.enterForeground()
            val old = nextOpened().connection
            val closed = CompletableDeferred<Unit>()
            socket.closing = closed

            old.deliver(SocketEvent.Closed)
            pass(1.minutes)
            assertNull(openedNow())

            closed.complete(Unit)
            assertNotNull(nextOpened())
            assertEquals(1, socket.openConnections.value)
        }

    // L-17: "every failure except L-20", so the 7th wait is up to 30 s. The host is not changed.
    @Test
    fun `L-17 the waits also grow without a network`() {
        val waits =
            List(50) { seed ->
                connectionTest(seed) {
                    livePrice.enterForeground()
                    val first = nextOpened().connection
                    loseNetwork()
                    first.deliver(SocketEvent.Closed)
                    fail(times = 5)
                    val last = nextOpened().connection
                    assertEquals(MAIN, last.address)
                    last.deliver(SocketEvent.Closed)
                    val failedAt = now
                    nextOpened().at - failedAt
                }
            }

        assertTrue(waits.max() in 20.seconds..30.seconds, "Longest: ${waits.max()}")
    }

    // L-20: the wait is as long as Binance says, also after a longer wait that background ended.
    @Test
    fun `L-20 an earlier longer wait does not make the wait of Binance longer`() {
        for (seed in 1..20) {
            connectionTest(seed) {
                livePrice.enterForeground()
                fail(times = 6)
                livePrice.enterBackground()
                livePrice.enterForeground()
                nextOpened().connection.deliver(SocketEvent.Refused(429, 2.seconds))

                assertEquals(now + 2.seconds, nextOpened().at)
            }
        }
    }

    @Test
    fun `2_8 the interval that is already chosen sends nothing and ids start again at 1`() =
        connectionTest {
            livePrice.enterForeground()
            val first = nextOpened().connection
            first.stayLive(1.seconds)
            livePrice.changeInterval("15m")
            pass(1.seconds)
            assertEquals(emptyList(), first.sent)

            livePrice.changeInterval("1h")
            pass(1.seconds)
            first.deliver(SocketEvent.Closed)
            val second = nextOpened().connection
            second.stayLive(1.seconds)
            livePrice.changeInterval("1d")
            pass(1.seconds)

            assertEquals(
                listOf(
                    """{"method":"UNSUBSCRIBE","params":["btcusdt@kline_1h"],"id":1}""",
                    """{"method":"SUBSCRIBE","params":["btcusdt@kline_1d"],"id":2}""",
                ),
                second.sent,
            )
        }

    // L-1: both screens are served by the one connection.
    @Test
    fun `L-14 two charts both get every candle`() =
        connectionTest {
            val taken = List(2) { mutableListOf<CandleEvent>() }
            for (chart in taken) {
                test.backgroundScope.launch { livePrice.candles.collect { chart += it } }
            }
            livePrice.enterForeground()
            val connection = nextOpened().connection
            connection.deliver(SocketEvent.Open)

            repeat(3) { connection.deliver(CANDLE) }
            openedNow()

            assertEquals(listOf(3, 3), taken.map { it.size })
        }
}
