package io.github.vaizakhter.papertrader.price

import io.github.vaizakhter.papertrader.fakes.FakeConnection
import io.github.vaizakhter.papertrader.money.Price
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class ShownPriceTest {
    private class Seen<T>(
        val at: Duration,
        val value: T,
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun <T> ConnectionSetup.record(values: StateFlow<T>): List<Seen<T>> {
        val seen = mutableListOf<Seen<T>>()
        test.backgroundScope.launch(UnconfinedTestDispatcher(test.testScheduler)) {
            values.collect { seen += Seen(now, it) }
        }
        return seen
    }

    // L-13: the screen may lag, so it is read a second later.
    private fun ConnectionSetup.assertShown(
        status: PriceStatus,
        lastPrice: Price?,
    ) {
        pass(1.seconds)
        assertEquals(ShownPrice(status, lastPrice), livePrice.shown.value)
    }

    private suspend fun ConnectionSetup.openLive(): FakeConnection {
        livePrice.enterForeground()
        return nextOpened().connection.also { it.stayLive(1.seconds) }
    }

    @Test
    fun `2_3 Connecting is shown while no connection was open yet`() =
        connectionTest {
            assertShown(PriceStatus.Connecting, lastPrice = null)

            livePrice.enterForeground()
            assertShown(PriceStatus.Connecting, lastPrice = null)

            nextOpened().connection.deliver(SocketEvent.Closed)
            nextOpened()
            assertShown(PriceStatus.Connecting, lastPrice = null)

            livePrice.enterBackground()
            assertShown(PriceStatus.Connecting, lastPrice = null)
        }

    @Test
    fun `2_3 an open connection is Waiting and a good price makes it Live`() =
        connectionTest {
            livePrice.enterForeground()
            val connection = nextOpened().connection

            connection.deliver(SocketEvent.Open)
            assertShown(PriceStatus.Waiting, lastPrice = null)

            connection.deliverTrade()
            assertShown(PriceStatus.Live, PRICE)
        }

    @Test
    fun `2_3 a connection lost before the first good price is Connecting`() =
        connectionTest {
            livePrice.enterForeground()
            val connection = nextOpened().connection
            connection.deliver(SocketEvent.Open)

            connection.deliver(SocketEvent.Closed)

            nextOpened()
            assertShown(PriceStatus.Connecting, lastPrice = null)
        }

    @Test
    fun `2_3 a bad price is Waiting and keeps the newest good price`() =
        connectionTest {
            val connection = openLive()
            val newest = Price(PRICE.cents + 1)
            connection.deliver(trade(newest.cents, id = 100))

            connection.deliver(trade(0, id = 101))
            assertShown(PriceStatus.Waiting, newest)

            connection.deliver(trade(PRICE.cents, id = 99))
            assertShown(PriceStatus.Waiting, newest)
        }

    @Test
    fun `2_3 a lost connection is Reconnecting with the last price until it is open again`() =
        connectionTest {
            openLive().deliver(SocketEvent.Closed)
            val connection = nextOpened().connection
            assertShown(PriceStatus.Reconnecting, PRICE)

            connection.deliver(SocketEvent.Open)
            assertShown(PriceStatus.Waiting, PRICE)
        }

    @Test
    fun `X-8 background and the return from it are Reconnecting with the last price`() =
        connectionTest {
            openLive()

            livePrice.enterBackground()
            assertShown(PriceStatus.Reconnecting, PRICE)

            livePrice.enterForeground()
            assertShown(PriceStatus.Reconnecting, PRICE)
        }

    @Test
    fun `2_3 no network is Offline and its return is Reconnecting`() =
        connectionTest {
            openLive()

            loseNetwork()
            assertShown(PriceStatus.Offline, PRICE)

            returnNetwork()
            assertShown(PriceStatus.Reconnecting, PRICE)
        }

    @Test
    fun `2_3 a start without a network is Offline`() =
        connectionTest {
            loseNetwork()
            livePrice.enterForeground()
            assertShown(PriceStatus.Offline, lastPrice = null)

            returnNetwork()
            assertShown(PriceStatus.Connecting, lastPrice = null)
        }

    // iOS can report the network wrongly, and the app still connects (decision 3 in design.md).
    @Test
    fun `2_3 a connection that works while iOS reports no network is Waiting and then Live`() =
        connectionTest {
            loseNetwork()
            livePrice.enterForeground()
            val connection = nextOpened().connection

            connection.deliver(SocketEvent.Open)
            assertShown(PriceStatus.Waiting, lastPrice = null)

            connection.deliverTrade()
            assertShown(PriceStatus.Live, PRICE)
        }

    // L-20: 60 s if Binance does not say.
    @Test
    fun `2_3 a 429 or 418 is Busy with the whole wait until the wait ends`() {
        val waits = listOf(Triple(429, 120.seconds, 120.seconds), Triple(418, null, 60.seconds))
        for ((status, retryAfter, left) in waits) {
            connectionTest {
                livePrice.enterForeground()
                pass(1.seconds)
                nextOpened().connection.deliver(SocketEvent.Refused(status, retryAfter))

                assertShown(PriceStatus.Busy(left), lastPrice = null)
                pass(left - 2.seconds)
                assertEquals(PriceStatus.Busy(left), livePrice.shown.value.status)

                assertShown(PriceStatus.Connecting, lastPrice = null)
            }
        }
    }

    @Test
    fun `2_3 Offline goes before Busy and both change while the state stays Disconnected`() =
        connectionTest {
            openLive().deliver(SocketEvent.Closed)
            val connection = nextOpened().connection
            pass(1.seconds)
            connection.deliver(SocketEvent.Refused(429, 120.seconds))
            assertShown(PriceStatus.Busy(120.seconds), PRICE)
            val states = record(livePrice.state)

            loseNetwork()
            assertShown(PriceStatus.Offline, PRICE)
            pass(28.seconds)
            returnNetwork()

            // 1 + 1 + 28 s of the 120 s are over.
            assertShown(PriceStatus.Busy(90.seconds), PRICE)
            assertEquals(listOf<PriceState>(PriceState.Disconnected), states.map { it.value })
        }

    @Test
    fun `2_3 a 429 without a network is Offline and Busy once the network returns`() =
        connectionTest {
            loseNetwork()
            livePrice.enterForeground()
            pass(1.seconds)
            nextOpened().connection.deliver(SocketEvent.Refused(429, 120.seconds))
            assertShown(PriceStatus.Offline, lastPrice = null)
            pass(19.seconds)

            returnNetwork()

            assertShown(PriceStatus.Busy(100.seconds), lastPrice = null)
        }

    @Test
    fun `2_3 a return from background during a 429 wait is Busy with the time that is left`() =
        connectionTest {
            livePrice.enterForeground()
            pass(1.seconds)
            nextOpened().connection.deliver(SocketEvent.Refused(429, 120.seconds))
            livePrice.enterBackground()
            assertShown(PriceStatus.Connecting, lastPrice = null)
            pass(49.seconds)

            livePrice.enterForeground()

            assertShown(PriceStatus.Busy(70.seconds), lastPrice = null)
        }

    @Test
    fun `L-13 prices and a network that comes and goes change it at most 4 times a second`() =
        connectionTest {
            livePrice.enterForeground()
            val connection = nextOpened().connection
            connection.deliver(SocketEvent.Open)
            val changes = record(livePrice.shown)

            repeat(200) {
                connection.deliver(trade(PRICE.cents + it, id = it.toLong()))
                pass(10.milliseconds)
            }
            connection.deliver(SocketEvent.Refused(429, 120.seconds))
            repeat(20) {
                loseNetwork()
                pass(50.milliseconds)
                returnNetwork()
                pass(50.milliseconds)
            }
            loseNetwork()

            assertShown(PriceStatus.Offline, Price(PRICE.cents + 199))
            val times = changes.drop(1).map { it.at }
            assertTrue(times.size >= 8, "$times")
            for (time in times) {
                assertTrue(times.count { it >= time && it < time + 1.seconds } <= 4, "$times")
            }
        }
}
