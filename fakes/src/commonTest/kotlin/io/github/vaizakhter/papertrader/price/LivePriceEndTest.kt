package io.github.vaizakhter.papertrader.price

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class LivePriceEndTest {
    // 2.2: `Timeout` is 10 s since the last good price.
    @Test
    fun `2_2 silence after a second price is Disconnected and closes the connection`() =
        connectionTest {
            livePrice.enterForeground()
            val connection = nextOpened().connection
            connection.stayLive(6.seconds)
            connection.deliverTrade()

            pass(9_999.milliseconds)
            assertEquals(PriceState.Live(PRICE), livePrice.state.value)
            pass(1.milliseconds)

            assertEquals(PriceState.Disconnected, livePrice.state.value)
            assertFalse(connection.deliver(CANDLE))
        }

    // L-16: disconnect in background.
    @Test
    fun `2_2 background closes the connection`() =
        connectionTest {
            livePrice.enterForeground()
            val connection = nextOpened().connection
            connection.deliver(SocketEvent.Open)

            livePrice.enterBackground()
            pass(1.seconds)

            assertFalse(connection.deliver(CANDLE))
        }

    // 2.2: `Lost` covers an error, and L-17 counts these replies as failures.
    @Test
    fun `2_2 a refused connection is Disconnected`() =
        connectionTest {
            livePrice.enterForeground()
            val connection = nextOpened().connection
            pass(1.seconds)

            connection.deliver(SocketEvent.Refused(status = 403, retryAfter = null))
            pass(0.seconds)

            assertEquals(PriceState.Disconnected, livePrice.state.value)
        }
}
