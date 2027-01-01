package io.github.vaizakhter.papertrader.price

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

// design.md: `left` is counted when the status begins, so "Retry 14:35" does not move.
class BusyTimeTest {
    @Test
    fun `2_3 an event during the wait does not count the time again`() =
        connectionTest {
            livePrice.enterForeground()
            nextOpened().connection.deliver(SocketEvent.Refused(429, 120.seconds))
            pass(50.seconds)

            livePrice.enterForeground()

            pass(1.seconds)
            assertEquals(PriceStatus.Busy(120.seconds), livePrice.shown.value.status)
        }

    @Test
    fun `2_3 a second 429 after the wait counts its own time`() =
        connectionTest {
            livePrice.enterForeground()
            nextOpened().connection.deliver(SocketEvent.Refused(429, 120.seconds))
            pass(119.seconds)

            nextOpened().connection.deliver(SocketEvent.Refused(429, 90.seconds))

            pass(1.seconds)
            assertEquals(PriceStatus.Busy(90.seconds), livePrice.shown.value.status)
        }
}
