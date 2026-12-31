package io.github.vaizakhter.papertrader.price

import io.github.vaizakhter.papertrader.fakes.FakeNetwork
import io.github.vaizakhter.papertrader.fakes.FakeSocket
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class LivePriceEndTest {
    private val socket = FakeSocket()

    private fun TestScope.livePrice() =
        LivePrice(
            socket,
            FakeNetwork(),
            testScheduler.timeSource,
            StandardTestDispatcher(testScheduler),
            Random(1),
            "btcusdt",
        ).also { it.enterForeground() }

    // 2.2: `Timeout` is 10 s since the last good price, so 16 s here. L-13: shown within 250 ms.
    @Test
    fun `2_2 silence after a second price is Disconnected and closes the connection`() =
        runTest {
            val livePrice = livePrice()
            val connection = socket.nextConnection()
            connection.deliver(SocketEvent.Open)
            connection.deliver(trade(5_107_505, id = 1))
            advanceTimeBy(6.seconds)
            connection.deliver(trade(5_107_600, id = 2))

            advanceTimeBy(11.seconds)

            assertEquals(PriceState.Disconnected, livePrice.state.value)
            assertFalse(connection.deliver(CANDLE))
        }

    // L-16: disconnect in background.
    @Test
    fun `2_2 background closes the connection`() =
        runTest {
            val livePrice = livePrice()
            val connection = socket.nextConnection()
            connection.deliver(SocketEvent.Open)

            livePrice.enterBackground()
            advanceTimeBy(1.seconds)

            assertFalse(connection.deliver(CANDLE))
        }

    // 2.2: `Lost` covers an error, and L-17 counts these replies as failures.
    @Test
    fun `2_2 a refused connection is Disconnected`() =
        runTest {
            val livePrice = livePrice()

            socket.nextConnection().deliver(SocketEvent.Refused(status = 403, retryAfter = null))
            advanceTimeBy(1.seconds)

            assertEquals(PriceState.Disconnected, livePrice.state.value)
        }
}
