package io.github.vaizakhter.papertrader.price

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val SEEDS = 200

class RetryTest {
    // L-17: the longest possible waits, and 30 s stays the longest.
    private val limits = listOf(1, 2, 4, 8, 16, 30, 30).map { it.seconds }

    private suspend fun ConnectionSetup.waitsAfter(failures: List<Failure>): List<Duration> {
        livePrice.enterForeground()
        var opened = nextOpened()
        return failures.map { failure ->
            failure(opened.connection)
            val failedAt = now
            opened = nextOpened()
            opened.at - failedAt
        }
    }

    private fun assertRandomUpTo(
        limit: Duration,
        waits: List<Duration>,
        message: String,
    ) {
        assertTrue(waits.all { it in Duration.ZERO..limit }, "$message: ${waits.max()}")
        assertTrue(waits.max() > limit * 9 / 10, "$message, longest: ${waits.max()}")
        assertTrue(waits.min() < limit / 10, "$message, shortest: ${waits.min()}")
    }

    @Test
    fun `L-17 the waits are random up to 1 2 4 8 16 and 30 s after every failure`() {
        val kinds = failures.values.toList()
        val runs =
            List(SEEDS) { seed ->
                connectionTest(seed) {
                    waitsAfter(limits.indices.map { kinds[(seed + it) % kinds.size] })
                }
            }

        for ((index, limit) in limits.withIndex()) {
            assertRandomUpTo(limit, runs.map { it[index] }, "Wait ${index + 1}")
        }
    }

    @Test
    fun `L-18 case 15 the waits keep growing while the connection drops after 2 s`() {
        val drop: Failure = {
            it.stayLive(2.seconds)
            it.deliver(SocketEvent.Closed)
        }
        val runs = List(SEEDS) { seed -> connectionTest(seed) { waitsAfter(limits.map { drop }) } }

        for ((index, limit) in limits.withIndex()) {
            assertRandomUpTo(limit, runs.map { it[index] }, "Wait ${index + 1}")
        }
    }

    // L-17 and L-18: after 3 failures the 4th wait is up to 8 s, or 1 s again after a reset.
    @Test
    fun `L-18 only 30 s of Live reset the wait`() {
        for ((live, limit) in listOf(29_999.milliseconds to 8.seconds, 30.seconds to 1.seconds)) {
            val waits =
                List(SEEDS) { seed ->
                    connectionTest(seed) {
                        livePrice.enterForeground()
                        fail(times = 3)
                        val connection = nextOpened().connection
                        connection.stayLive(live)
                        connection.deliver(SocketEvent.Closed)
                        val failedAt = now
                        nextOpened().at - failedAt
                    }
                }

            assertRandomUpTo(limit, waits, "After $live of Live")
        }
    }

    // L-18: 20 s and 20 s are not 30 s without a break, so the 4th wait is still up to 8 s.
    @Test
    fun `L-18 a bad price starts the 30 s of Live again`() {
        val waits =
            List(SEEDS) { seed ->
                connectionTest(seed) {
                    livePrice.enterForeground()
                    fail(times = 3)
                    val connection = nextOpened().connection
                    connection.stayLive(20.seconds)
                    connection.deliver("abc")
                    connection.stayLive(20.seconds)
                    connection.deliver(SocketEvent.Closed)
                    val failedAt = now
                    nextOpened().at - failedAt
                }
            }

        assertRandomUpTo(8.seconds, waits, "After a break")
    }

    // L-17: after 3 failures the next wait is up to 8 s, with or without a 429 or 418 in between.
    @Test
    fun `L-17 a 429 or 418 does not change the next wait`() {
        for (status in listOf(429, 418)) {
            val waits =
                List(SEEDS) { seed ->
                    connectionTest(seed) {
                        livePrice.enterForeground()
                        fail(times = 3)
                        nextOpened().connection.deliver(SocketEvent.Refused(status, 5.seconds))
                        nextOpened().connection.deliver(SocketEvent.Closed)
                        val failedAt = now
                        nextOpened().at - failedAt
                    }
                }

            assertRandomUpTo(8.seconds, waits, "After $status")
        }
    }

    @Test
    fun `L-5 every way to lose a connection blocks at once and ends in a Live one`() {
        for ((name, failure) in failures) {
            connectionTest {
                livePrice.enterForeground()
                val connection = nextOpened().connection
                connection.stayLive(1.seconds)
                assertNotNull(livePrice.takePrice(), name)

                failure(connection)
                assertNull(livePrice.takePrice(), name)

                nextOpened(within = 1.seconds).connection.stayLive(1.seconds)
                assertNotNull(livePrice.takePrice(), name)
            }
        }
    }

    @Test
    fun `L-4 the app is Live again after 10 s without a price`() =
        connectionTest<Unit> {
            livePrice.enterForeground()
            nextOpened().connection.stayLive(1.seconds)
            pass(9.seconds)

            val connection = nextOpened().connection
            connection.deliver(SocketEvent.Open)
            assertNull(livePrice.takePrice())

            connection.deliverTrade()
            assertNotNull(livePrice.takePrice())
        }

    @Test
    fun `L-19 losing the network blocks at once and its return connects at once`() {
        for (seed in 1..20) {
            connectionTest(seed) {
                livePrice.enterForeground()
                fail(times = 6)
                nextOpened().connection.stayLive(1.seconds)
                assertNotNull(livePrice.takePrice())

                loseNetwork()
                assertNull(livePrice.takePrice())
                pass(1.milliseconds)
                returnNetwork()

                assertEquals(now, openedNow()?.at)
            }
        }
    }

    @Test
    fun `L-16 nothing connects in background and the return connects at once`() {
        val waits = listOf(SocketEvent.Closed, SocketEvent.Refused(429, 60.seconds))
        for (end in waits) {
            connectionTest {
                livePrice.enterForeground()
                fail(times = 6)
                nextOpened().connection.deliver(end)

                livePrice.enterBackground()
                pass(5.minutes)
                assertNull(openedNow(), "$end")
                livePrice.enterForeground()

                val opened = assertNotNull(openedNow(), "$end")
                opened.connection.deliver(SocketEvent.Open)
                assertNull(livePrice.takePrice())
                opened.connection.deliverTrade()
                assertNotNull(livePrice.takePrice())
            }
        }
    }

    // L-16: at once, also when the app was in the middle of a wait of L-17.
    @Test
    fun `L-16 a short time in background ends the wait`() {
        for (seed in 1..20) {
            connectionTest(seed) {
                livePrice.enterForeground()
                fail(times = 6)

                livePrice.enterBackground()
                pass(1.milliseconds)
                livePrice.enterForeground()

                assertEquals(now, openedNow()?.at)
            }
        }
    }
}
