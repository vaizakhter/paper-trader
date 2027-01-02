package io.github.vaizakhter.papertrader.price

import io.github.vaizakhter.papertrader.fakes.FakeConnection
import io.github.vaizakhter.papertrader.fakes.FakeNetwork
import io.github.vaizakhter.papertrader.fakes.FakeSocket
import io.github.vaizakhter.papertrader.money.Price
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIsNot
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource
import kotlin.time.TimeSource

@OptIn(ExperimentalCoroutinesApi::class)
class LivePriceTest {
    private class Setup(
        val test: TestScope,
        time: TimeSource.WithComparableMarks,
    ) {
        val socket = FakeSocket()
        val livePrice =
            LivePrice(
                socket,
                FakeNetwork(),
                time,
                StandardTestDispatcher(test.testScheduler),
                Random(1),
                "btcusdt",
            )

        suspend fun open(): FakeConnection {
            livePrice.enterForeground()
            return socket.nextConnection().also { it.deliver(SocketEvent.Open) }
        }

        // L-13: the screen may lag, so it is read a second later.
        fun shownState(): PriceState {
            test.advanceTimeBy(1.seconds)
            return livePrice.state.value
        }
    }

    // `runTest` would never end if a bug left the app retrying in background.
    private fun liveTest(
        time: TimeSource.WithComparableMarks? = null,
        body: suspend Setup.() -> Unit,
    ) {
        val test = TestScope()
        val result = test.async { Setup(test, time ?: test.testScheduler.timeSource).body() }
        do {
            val before = test.currentTime
            test.runCurrent()
        } while (result.isActive && test.currentTime > before)
        result.getCompleted()
    }

    @Test
    fun `2_5 case 1 without a live price trading is blocked`() =
        liveTest {
            assertEquals(PriceState.Stopped, livePrice.state.value)
            assertNull(livePrice.takePrice())

            open()

            assertNull(livePrice.takePrice())
            assertEquals(PriceState.Waiting, shownState())
        }

    @Test
    fun `B-2 the price follows new trades`() =
        liveTest {
            val connection = open()

            for ((id, cents) in listOf(5_107_505L, 5_107_600L, 5_000_000L).withIndex()) {
                connection.deliver(trade(cents, id.toLong()))
                assertEquals(Price(cents), livePrice.takePrice())
                assertEquals(PriceState.Live(Price(cents)), shownState())
            }
        }

    @Test
    fun `L-3 the price is traded on until just before it is 10 s old`() =
        liveTest {
            open().deliver(trade(5_107_505, id = 1))

            test.advanceTimeBy(9_999.milliseconds)
            assertEquals(Price(5_107_505), livePrice.takePrice())

            test.advanceTimeBy(1.milliseconds)
            assertNull(livePrice.takePrice())
        }

    // While a phone sleeps, no timer of the app runs, so only the time source moves here.
    @Test
    fun `L-2 L-10 the time that the phone sleeps counts in the age of the price`() {
        val time = TestTimeSource()
        liveTest(time) {
            open().deliver(trade(5_107_505, id = 1))

            time += 9_999.milliseconds
            assertEquals(Price(5_107_505), livePrice.takePrice())

            time += 1.milliseconds
            assertNull(livePrice.takePrice())
        }
    }

    @Test
    fun `L-4 candles alone do not keep the price live`() =
        liveTest {
            val connection = open()
            connection.deliver(trade(5_107_505, id = 1))

            repeat(10) {
                test.advanceTimeBy(1.seconds)
                connection.deliver(CANDLE)
            }

            assertNull(livePrice.takePrice())
            assertIsNot<PriceState.Live>(shownState())
        }

    @Test
    fun `L-4 a price every 6 s stays live on one connection`() =
        liveTest {
            val connection = open()

            repeat(10) {
                connection.deliver(trade(5_107_505, id = it.toLong()))
                test.advanceTimeBy(6.seconds)
                assertEquals(Price(5_107_505), livePrice.takePrice())
            }

            assertTrue(socket.hasNoNewConnection())
        }

    @Test
    fun `L-5 a dropped connection blocks at once`() =
        liveTest {
            val connection = open()
            connection.deliver(trade(5_107_505, id = 1))
            test.advanceTimeBy(1.seconds)

            connection.deliver(SocketEvent.Closed)

            assertNull(livePrice.takePrice())
        }

    @Test
    fun `L-6 a bad price blocks until the next good one`() =
        liveTest {
            val connection = open()
            connection.deliver(trade(5_107_505, id = 1))

            connection.deliver("abc")
            assertNull(livePrice.takePrice())

            connection.deliver(trade(5_107_600, id = 2))
            assertEquals(Price(5_107_600), livePrice.takePrice())
        }

    @Test
    fun `L-7 trade 100 after trade 101 does not move the price`() =
        liveTest {
            val connection = open()
            connection.deliver(trade(5_107_505, id = 101))

            connection.deliver(trade(5_000_000, id = 100))

            assertEquals(Price(5_107_505), livePrice.takePrice())
            assertEquals(PriceState.Live(Price(5_107_505)), shownState())
        }

    @Test
    fun `2_5 case 11 background blocks at once and the return waits for a new price`() =
        liveTest {
            open().deliver(trade(5_107_505, id = 101))

            livePrice.enterBackground()
            assertNull(livePrice.takePrice())
            assertEquals(PriceState.Stopped, shownState())

            val connection = open()
            assertNull(livePrice.takePrice())

            connection.deliver(trade(5_107_600, id = 5))
            assertEquals(Price(5_107_600), livePrice.takePrice())
        }

    // L-11: the order that was asked for first gets the price of its turn.
    @Test
    fun `L-11 an order before a disconnect is filled and one after it is not`() =
        liveTest {
            val connection = open()
            connection.deliver(trade(5_107_505, id = 1))

            val before = test.async { livePrice.takePrice() }
            val closing = test.launch { connection.deliver(SocketEvent.Closed) }
            closing.join()
            val after = livePrice.takePrice()

            assertEquals(Price(5_107_505), before.await())
            assertNull(after)
        }

    @Test
    fun `L-13 the screen changes at most 4 times a second and trades use the newest price`() =
        liveTest {
            val changes = mutableListOf<Pair<Long, PriceState>>()
            test.backgroundScope.launch(UnconfinedTestDispatcher(test.testScheduler)) {
                livePrice.state.collect { changes += test.currentTime to it }
            }
            val connection = open()

            repeat(300) {
                val cents = 5_000_000L + it
                connection.deliver(trade(cents, id = it.toLong()))
                assertEquals(Price(cents), livePrice.takePrice())
                test.advanceTimeBy(10.milliseconds)
            }

            assertEquals(PriceState.Live(Price(5_000_299)), shownState())
            val times = changes.drop(1).map { it.first }
            assertTrue(times.size >= 4, "$changes")
            for (time in times) {
                assertTrue(times.count { it in time until time + 1_000 } <= 4, "$changes")
            }
        }

    @Test
    fun `L-13 a price in a quiet market reaches the screen without another one`() =
        liveTest {
            val connection = open()
            connection.deliver(trade(5_107_505, id = 1))
            connection.deliver(trade(5_107_600, id = 2))
            test.runCurrent()

            assertEquals(PriceState.Live(Price(5_107_600)), shownState())
        }
}
