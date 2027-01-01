package io.github.vaizakhter.papertrader.price

import io.github.vaizakhter.papertrader.fakes.FakeNetwork
import io.github.vaizakhter.papertrader.fakes.FakeSocket
import io.github.vaizakhter.papertrader.money.Price
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource

class LivePriceThreadsTest {
    private fun onThreads(body: suspend CoroutineScope.() -> Unit) =
        runBlocking(Dispatchers.Default) { withTimeout(1.minutes, body) }

    private fun livePrice(socket: FakeSocket) =
        LivePrice(
            socket,
            FakeNetwork(),
            TimeSource.Monotonic,
            Dispatchers.Default,
            Random(1),
            "btcusdt",
        )

    private class Taken(
        val began: Long,
        val price: Price?,
        val ended: Long,
    )

    // L-11: one queue has one order, so the prices taken are old, then new, then none, and an
    // order that begins after another has ended never gets an earlier one of these.
    @Test
    fun `LT-4 price, disconnect and Confirm at the same instant have one order`() =
        onThreads {
            repeat(500) { round ->
                val old = Price(5_000_000L + round)
                val new = Price(6_000_000L + round)
                val steps = listOf(old, new, null)
                val clock = AtomicLong()
                val socket = FakeSocket()
                val livePrice = livePrice(socket)
                livePrice.enterForeground()
                val connection = socket.nextConnection()
                connection.deliver(SocketEvent.Open)
                connection.deliver(trade(old.cents, id = 1))
                assertEquals(old, livePrice.takePrice())

                val taken =
                    coroutineScope {
                        launch { connection.deliver(trade(new.cents, id = 2)) }
                        launch { connection.deliver(SocketEvent.Closed) }
                        List(8) {
                            async {
                                List(20) {
                                    val began = clock.incrementAndGet()
                                    val price = livePrice.takePrice()
                                    Taken(began, price, clock.incrementAndGet())
                                }
                            }
                        }.awaitAll().flatten()
                    }

                assertNull(livePrice.takePrice(), "Round $round")
                assertTrue(taken.all { it.price in steps }, "Round $round")
                for (first in taken) {
                    for (second in taken) {
                        val isLater = first.ended < second.began
                        val goesBack = steps.indexOf(second.price) < steps.indexOf(first.price)
                        assertTrue(
                            !(isLater && goesBack),
                            "Round $round: ${second.price} after ${first.price}",
                        )
                    }
                }
                livePrice.enterBackground()
            }
        }

    private fun usedMemory(): Long {
        repeat(3) { System.gc() }
        return Runtime.getRuntime().run { totalMemory() - freeMemory() }
    }

    // L-12: 2 million prices. Kept in a list, even 8 bytes for each would be 16 MB.
    @Test
    fun `L-12 2 million prices during a slow screen leave the memory flat`() =
        onThreads {
            val socket = FakeSocket()
            val livePrice = livePrice(socket)
            livePrice.enterForeground()
            val connection = socket.nextConnection()
            connection.deliver(SocketEvent.Open)
            val slowScreen = launch { livePrice.state.collect { awaitCancellation() } }
            connection.deliver(trade(5_000_000, id = 0))
            val before = usedMemory()

            for (id in 1L..2_000_000) {
                connection.deliver(trade(5_000_000 + id % 1_000, id))
            }

            val grown = usedMemory() - before
            assertEquals(Price(5_000_000), livePrice.takePrice())
            assertTrue(grown < 8_000_000, "$grown bytes more")
            slowScreen.cancel()
            livePrice.enterBackground()
        }
}
