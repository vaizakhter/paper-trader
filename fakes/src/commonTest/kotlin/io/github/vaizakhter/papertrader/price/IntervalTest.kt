package io.github.vaizakhter.papertrader.price

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds

class IntervalTest {
    // 2.8: the messages that change the interval, each with the next `id`.
    private fun messages(
        old: String,
        new: String,
        firstId: Int,
    ) = listOf(
        """{"method":"UNSUBSCRIBE","params":["btcusdt@kline_$old"],"id":$firstId}""",
        """{"method":"SUBSCRIBE","params":["btcusdt@kline_$new"],"id":${firstId + 1}}""",
    )

    private fun address(
        address: String,
        interval: String,
    ) = address.replace("15m", interval)

    @Test
    fun `2_5 case 16 a new interval stays Live on the same connection`() =
        connectionTest {
            livePrice.enterForeground()
            val connection = nextOpened().connection
            connection.stayLive(1.seconds)

            livePrice.changeInterval("1h")
            pass(1.seconds)
            assertEquals(messages("15m", "1h", firstId = 1), connection.sent)
            for (id in 1..2) connection.deliver("""{"result":null,"id":$id}""")
            livePrice.changeInterval("1d")
            pass(1.seconds)

            val sent = messages("15m", "1h", firstId = 1) + messages("1h", "1d", firstId = 3)
            assertEquals(sent, connection.sent)
            assertEquals(PRICE, livePrice.takePrice())
            assertEquals(PriceState.Live(PRICE), livePrice.state.value)
            assertNull(openedNow())
        }

    // 2.8: nothing can be sent before the connection is open, and its address has the old interval.
    @Test
    fun `2_8 an interval chosen while connecting is sent once the connection is open`() =
        connectionTest {
            livePrice.enterForeground()
            val connection = nextOpened().connection

            livePrice.changeInterval("1h")
            pass(1.seconds)
            connection.deliver(SocketEvent.Open)
            pass(1.seconds)

            assertEquals(messages("15m", "1h", firstId = 1), connection.sent)
        }

    @Test
    fun `2_8 every later connection has the chosen interval in its address`() =
        connectionTest {
            livePrice.enterForeground()
            val first = nextOpened().connection
            first.stayLive(1.seconds)
            livePrice.changeInterval("1h")
            first.deliver(SocketEvent.Closed)

            val second = nextOpened().connection
            second.stayLive(1.seconds)
            assertEquals(address(MAIN, "1h"), second.address)
            assertEquals(emptyList(), second.sent)
            second.deliver(SocketEvent.Closed)
            livePrice.changeInterval("1d")

            val third = nextOpened().connection
            assertEquals(address(MAIN, "1d"), third.address)
            third.deliver(SocketEvent.Closed)
            assertEquals(address(BACKUP, "1d"), nextOpened().connection.address)

            livePrice.enterBackground()
            livePrice.enterForeground()
            assertEquals(address(BACKUP, "1d"), nextOpened().connection.address)
        }
}
