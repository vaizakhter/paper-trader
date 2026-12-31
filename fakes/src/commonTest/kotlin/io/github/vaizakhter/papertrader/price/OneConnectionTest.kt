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

class OneConnectionTest {
    @Test
    fun `L-1 two screens share one connection`() =
        connectionTest {
            repeat(2) {
                test.backgroundScope.launch { livePrice.state.collect {} }
                test.backgroundScope.launch { livePrice.candles.collect {} }
                livePrice.enterForeground()
            }

            nextOpened().connection.stayLive(1.minutes)

            assertNull(openedNow())
            assertEquals(1, socket.openConnections.value)
        }

    // The next try is due within 1 s (L-17), so 5 s without one means that the app waits.
    @Test
    fun `L-15 the old connection is fully closed before the next one opens`() {
        val ends: Map<String, Failure> =
            failures +
                mapOf(
                    "background" to {
                        livePrice.enterBackground()
                        livePrice.enterForeground()
                    },
                    "network" to {
                        loseNetwork()
                        returnNetwork()
                    },
                )
        for ((name, end) in ends) {
            connectionTest {
                livePrice.enterForeground()
                val old = nextOpened().connection
                val closed = CompletableDeferred<Unit>()
                socket.closing = closed

                end(old)
                pass(5.seconds)
                assertNull(openedNow(), name)

                closed.complete(Unit)
                assertNotNull(nextOpened(within = 1.seconds), name)
                assertEquals(1, socket.openConnections.value, name)
            }
        }
    }

    // L-15: a timer that is left behind reads the time too, so 1,000 of them are easy to see.
    @Test
    fun `L-15 after 1000 connections one timer and one connection are left`() {
        val reads =
            listOf(0, 1_000).map { connections ->
                connectionTest {
                    livePrice.enterForeground()
                    repeat(connections) {
                        val connection = nextOpened().connection
                        connection.stayLive(1.seconds)
                        when (it % 3) {
                            0 -> {
                                loseNetwork()
                                returnNetwork()
                            }

                            1 -> {
                                livePrice.enterBackground()
                                livePrice.enterForeground()
                            }

                            else -> {
                                connection.deliver(SocketEvent.Closed)
                            }
                        }
                    }
                    val connection = nextOpened().connection
                    val before = timeReads
                    connection.stayLive(1.minutes)

                    assertEquals(1, socket.openConnections.value)
                    timeReads - before
                }
            }

        assertTrue(reads[1] <= 2 * reads[0], "Reads of the time: $reads")
    }
}
