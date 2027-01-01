package io.github.vaizakhter.papertrader.price

import io.github.vaizakhter.papertrader.money.Price
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIsNot
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val FIRST_CENTS = 5_000_000L

class SpeedTest {
    private class Change(
        val at: Duration,
        val state: PriceState,
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun ConnectionSetup.recordScreen(): List<Change> {
        val changes = mutableListOf<Change>()
        test.backgroundScope.launch(UnconfinedTestDispatcher(test.testScheduler)) {
            livePrice.state.collect { changes += Change(now, it) }
        }
        return changes
    }

    private fun assertAtMost4ASecond(changes: List<Change>) {
        for (first in changes) {
            val inOneSecond = changes.count { it.at >= first.at && it.at < first.at + 1.seconds }
            assertTrue(inOneSecond <= 4, "$inOneSecond changes from ${first.at}")
        }
    }

    // A price that a newer one has replaced counts as shown when the newer one is.
    @Test
    fun `N-3 95 percent of 1000 prices are in the screen's state within 250 ms`() =
        connectionTest<Unit> {
            val screen = recordScreen()
            livePrice.enterForeground()
            val connection = nextOpened().connection
            connection.deliver(SocketEvent.Open)
            val random = Random(1)

            val arrivals =
                List(1_000) {
                    connection.deliver(trade(FIRST_CENTS + it, id = it.toLong()))
                    now.also { pass(random.nextInt(1, 50).milliseconds) }
                }
            pass(1.seconds)

            val delays =
                arrivals.mapIndexed { i, arrival ->
                    val shown =
                        screen.first {
                            it.state is PriceState.Live && it.state.price.cents >= FIRST_CENTS + i
                        }
                    shown.at - arrival
                }
            assertTrue(delays.sorted()[949] <= 250.milliseconds, "${delays.sorted()[949]}")
            assertAtMost4ASecond(screen.drop(1))
        }

    @Test
    fun `N-5 the app itself adds no time to the first price`() =
        connectionTest {
            livePrice.enterForeground()
            val opened = assertNotNull(openedNow())
            assertEquals(Duration.ZERO, opened.at)
            pass(1.seconds)
            opened.connection.deliver(SocketEvent.Open)
            pass(1.seconds)

            opened.connection.deliver(trade(PRICE.cents, id = 1))

            assertEquals(2.seconds, now)
            assertEquals(PRICE, livePrice.takePrice())
            assertEquals(PriceState.Live(PRICE), livePrice.state.value)
        }

    @Test
    fun `N-5 a server that answers after 9_999 s is in time`() =
        connectionTest {
            livePrice.enterForeground()
            val connection = nextOpened().connection

            pass(9_999.milliseconds)
            connection.stayLive(1.seconds)

            assertEquals(PRICE, livePrice.takePrice())
        }

    // L-21: the third failure in a row switches to the backup.
    @Test
    fun `N-5 a server that does not answer for 10 s is a failure`() =
        connectionTest {
            livePrice.enterForeground()
            repeat(3) {
                val connection = nextOpened().connection
                pass(10.seconds)
                assertFalse(connection.deliver(SocketEvent.Open))
            }

            assertEquals(BACKUP, nextOpened().connection.address)
        }

    @Test
    fun `N-6 a silent server leaves the screen Live until just before 10 s`() =
        connectionTest<Unit> {
            livePrice.enterForeground()
            val connection = nextOpened().connection
            connection.stayLive(1.minutes)
            connection.deliverTrade()

            pass(9_999.milliseconds)
            assertEquals(PriceState.Live(PRICE), livePrice.state.value)

            pass(1.milliseconds)
            assertIsNot<PriceState.Live>(livePrice.state.value)
            assertNull(livePrice.takePrice())
        }

    // With an odd seed no try gets an answer, so one can still run when the network returns (L-19).
    @Test
    fun `N-7 after 20 times without a network the app itself adds no time`() {
        for (seed in 1..20) {
            connectionTest(seed) {
                livePrice.enterForeground()
                nextOpened().connection.stayLive(1.seconds)
                loseNetwork()
                val end = now + Random(seed).nextInt(1, 300).seconds
                while (now < end) {
                    val running = openedNow()?.connection
                    if (seed % 2 == 0) running?.deliver(SocketEvent.Closed)
                    pass(100.milliseconds)
                }
                openedNow()

                returnNetwork()
                val opened = assertNotNull(openedNow(), "Seed $seed")
                assertEquals(now, opened.at, "Seed $seed")
                pass(1.seconds)
                opened.connection.deliver(SocketEvent.Open)
                pass(1.seconds)
                opened.connection.deliverTrade()

                assertEquals(PRICE, livePrice.takePrice(), "Seed $seed")
                assertEquals(PriceState.Live(PRICE), livePrice.state.value, "Seed $seed")
            }
        }
    }

    // `deliver` waits until the app has read the message. Time stands still meanwhile, so the test
    // fails if a price has to wait for its turn.
    @Test
    fun `N-8 1000 prices a second for 10 s leave no queue and the last price`() =
        connectionTest {
            val screen = recordScreen()
            livePrice.enterForeground()
            val connection = nextOpened().connection
            connection.deliver(SocketEvent.Open)

            for (i in 0L until 10_000) {
                connection.deliver(trade(FIRST_CENTS + i, id = i))
                if (i % 100 == 0L) assertEquals(Price(FIRST_CENTS + i), livePrice.takePrice())
                pass(1.milliseconds)
            }

            val last = Price(FIRST_CENTS + 9_999)
            assertEquals(last, livePrice.takePrice())
            pass(250.milliseconds)
            assertEquals(PriceState.Live(last), livePrice.state.value)
            assertAtMost4ASecond(screen.drop(1))
        }
}
