package io.github.vaizakhter.papertrader.price

import io.github.vaizakhter.papertrader.fakes.FakeNetwork
import io.github.vaizakhter.papertrader.fakes.FakeSocket
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource

class ConnectionMemoryTest {
    private fun usedMemory(): Long {
        repeat(3) { System.gc() }
        return Runtime.getRuntime().run { totalMemory() - freeMemory() }
    }

    // LT-9 asks for 1,000 times. 10 times that makes a leak of 200 bytes each 2 MB.
    @Test
    fun `LT-9 connecting and opening the screen again and again returns the memory`() =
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

                suspend fun connectAndDisconnect(times: Int) =
                    repeat(times) {
                        val start = CoroutineStart.UNDISPATCHED
                        val price = launch(start = start) { livePrice.state.collect {} }
                        val chart = launch(start = start) { livePrice.candles.collect {} }
                        livePrice.enterForeground()
                        val connection = socket.nextConnection()
                        connection.deliver(SocketEvent.Open)
                        connection.deliver(trade(5_107_505, id = 1))
                        connection.deliver(CANDLE)
                        livePrice.enterBackground()
                        livePrice.takePrice()
                        price.cancel()
                        chart.cancel()
                    }

                connectAndDisconnect(times = 1_000)
                val before = usedMemory()

                connectAndDisconnect(times = 10_000)

                val grown = usedMemory() - before
                assertTrue(grown < 2_000_000, "$grown bytes more")
            }
        }
}
