package io.github.vaizakhter.papertrader.price

import io.github.vaizakhter.papertrader.fakes.FakeNetwork
import io.github.vaizakhter.papertrader.fakes.FakeSocket
import io.github.vaizakhter.papertrader.money.Price
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource

class LivePriceOrderTest {
    // L-11: one at a time, in the order in which they were asked for.
    @Test
    fun `L-11 an order right after going to background is blocked on many threads`() =
        runBlocking(Dispatchers.Default) {
            withTimeout(1.minutes) {
                val socket = FakeSocket()
                val livePrice =
                    LivePrice(
                        socket,
                        FakeNetwork(),
                        TimeSource.Monotonic,
                        Dispatchers.Default,
                        Random(1),
                        "btcusdt",
                    )

                repeat(500) { round ->
                    livePrice.enterForeground()
                    val connection = socket.nextConnection()
                    connection.deliver(SocketEvent.Open)
                    connection.deliver(trade(5_107_505, id = 1))
                    assertEquals(Price(5_107_505), livePrice.takePrice(), "Round $round")

                    livePrice.enterBackground()

                    assertNull(livePrice.takePrice(), "Round $round")
                }
            }
        }
}
