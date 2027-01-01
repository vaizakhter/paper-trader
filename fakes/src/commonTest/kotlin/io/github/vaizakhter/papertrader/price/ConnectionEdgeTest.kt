package io.github.vaizakhter.papertrader.price

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.launch
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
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

    private class HeldBack : CoroutineDispatcher() {
        private val blocks = ArrayDeque<Runnable>()

        override fun dispatch(
            context: CoroutineContext,
            block: Runnable,
        ) {
            blocks += block
        }

        fun run() {
            while (true) blocks.removeFirstOrNull()?.run() ?: return
        }
    }

    // L-14: "65 updates wait unread", also when the chart has not read any update before.
    @Test
    fun `L-14 an overflow before the first read reloads the chart and 64 updates do not`() {
        for ((updates, reloads) in listOf(64 to 0, 65 to 1)) {
            connectionTest {
                val chart = HeldBack()
                val taken = mutableListOf<CandleEvent>()
                livePrice.enterForeground()
                val connection = nextOpened().connection
                connection.deliver(SocketEvent.Open)
                connection.deliver(CANDLE)
                test.backgroundScope.launch(chart) { livePrice.candles.collect { taken += it } }
                chart.run()

                repeat(updates) { connection.deliver(CANDLE) }
                chart.run()

                assertEquals(reloads, taken.count { it == CandleEvent.Reload }, "$updates")
                assertEquals(64, taken.count { it is CandleEvent.Update }, "$updates")
            }
        }
    }

    // L-17 and L-18: failure 5 waits up to 16 s, and only 30 s of `Live` would reset that.
    @Test
    fun `L-18 a network return or background does not reset the next wait`() {
        val interruptions: Map<String, ConnectionSetup.() -> Unit> =
            mapOf(
                "network" to {
                    loseNetwork()
                    returnNetwork()
                },
                "background" to {
                    livePrice.enterBackground()
                    livePrice.enterForeground()
                },
            )
        for ((name, interrupt) in interruptions) {
            val waits =
                List(50) { seed ->
                    connectionTest(seed) {
                        livePrice.enterForeground()
                        fail(times = 4)
                        interrupt()
                        nextOpened().connection.deliver(SocketEvent.Closed)
                        val failedAt = now
                        nextOpened().at - failedAt
                    }
                }

            assertTrue(waits.max() in 9.seconds..16.seconds, "$name, longest: ${waits.max()}")
        }
    }

    // L-19: the dropped try is not a failure, so the next one is number 3: a wait up to 4 s
    // (L-17) and then the backup host (L-21).
    @Test
    fun `L-19 a network return drops a try without an answer and starts a new one at once`() {
        val waits =
            List(50) { seed ->
                connectionTest(seed) {
                    livePrice.enterForeground()
                    fail(times = 2)
                    loseNetwork()
                    val old = nextOpened().connection
                    pass(1.seconds)

                    returnNetwork()

                    val new = assertNotNull(openedNow())
                    assertEquals(now, new.at)
                    assertFalse(old.deliver(SocketEvent.Open))
                    assertEquals(1, socket.openConnections.value)
                    assertEquals(MAIN, new.connection.address)
                    new.connection.deliver(SocketEvent.Closed)
                    val failedAt = now
                    val next = nextOpened()
                    assertEquals(BACKUP, next.connection.address)
                    next.at - failedAt
                }
            }

        assertTrue(waits.max() in 3.seconds..4.seconds, "Longest: ${waits.max()}")
    }

    @Test
    fun `L-20 less than 1 s counts as not said`() {
        val waits =
            listOf(
                Duration.ZERO to 60.seconds,
                999.milliseconds to 60.seconds,
                1.seconds to 1.seconds,
            )
        for ((said, wait) in waits) {
            connectionTest {
                livePrice.enterForeground()
                nextOpened().connection.deliver(SocketEvent.Refused(429, said))

                assertEquals(now + wait, nextOpened(within = 2.minutes).at, "$said")
            }
        }
    }

    // C-5: at most one change a second, the first at once, and then only the last choice.
    @Test
    fun `C-5 quick changes of the interval send the first at once and the last a second later`() =
        connectionTest {
            livePrice.enterForeground()
            val connection = nextOpened().connection
            connection.stayLive(1.seconds)
            val first =
                listOf(
                    """{"method":"UNSUBSCRIBE","params":["btcusdt@kline_15m"],"id":1}""",
                    """{"method":"SUBSCRIBE","params":["btcusdt@kline_1h"],"id":2}""",
                )
            val last =
                listOf(
                    """{"method":"UNSUBSCRIBE","params":["btcusdt@kline_1h"],"id":3}""",
                    """{"method":"SUBSCRIBE","params":["btcusdt@kline_1w"],"id":4}""",
                )

            livePrice.changeInterval("1h")
            pass(Duration.ZERO)
            assertEquals(first, connection.sent)
            livePrice.changeInterval("1d")
            pass(500.milliseconds)
            livePrice.changeInterval("1w")
            pass(499.milliseconds)
            assertEquals(first, connection.sent)
            pass(1.milliseconds)

            assertEquals(first + last, connection.sent)
        }
}
