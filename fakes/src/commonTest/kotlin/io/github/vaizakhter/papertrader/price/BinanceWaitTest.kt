package io.github.vaizakhter.papertrader.price

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class BinanceWaitTest {
    // L-20: as long as Binance says, and 60 s if it does not say.
    private val replies =
        listOf(
            SocketEvent.Refused(429, 120.seconds) to 120.seconds,
            SocketEvent.Refused(418, 90.seconds) to 90.seconds,
            SocketEvent.Refused(429, null) to 60.seconds,
            SocketEvent.Refused(418, null) to 60.seconds,
        )

    private val interruptions: Map<String, ConnectionSetup.() -> Unit> =
        mapOf(
            "nothing" to {},
            "case 14, network returns" to {
                loseNetwork()
                pass(1.seconds)
                returnNetwork()
            },
            "case 24, background and return" to {
                livePrice.enterBackground()
                pass(1.seconds)
                livePrice.enterForeground()
            },
        )

    @Test
    fun `L-20 cases 14 and 24 nothing shortens the wait that Binance asks for`() {
        for ((reply, wait) in replies) {
            for ((name, interrupt) in interruptions) {
                connectionTest {
                    livePrice.enterForeground()
                    nextOpened().connection.deliver(reply)
                    val askedAt = now
                    pass(20.seconds)

                    interrupt()

                    assertEquals(wait, nextOpened(within = 3.minutes).at - askedAt, "$reply, $name")
                }
            }
        }
    }

    // L-20 and L-21: the wait and the host are kept in memory only, so a new start has neither.
    @Test
    fun `L-20 case 25 a new start asks the main host at once and waits as told`() =
        connectionTest {
            livePrice.enterForeground()
            fail(times = 3)
            val before = nextOpened().connection
            assertEquals(BACKUP, before.address)
            before.deliver(SocketEvent.Refused(429, 10.minutes))
            livePrice.enterBackground()

            newStart().enterForeground()
            val opened = assertNotNull(openedNow())
            assertEquals(MAIN, opened.connection.address)
            opened.connection.deliver(SocketEvent.Refused(429, 30.seconds))

            assertEquals(now + 30.seconds, nextOpened(within = 1.minutes).at)
        }
}
