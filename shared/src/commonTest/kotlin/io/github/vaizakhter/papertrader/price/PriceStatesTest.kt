package io.github.vaizakhter.papertrader.price

import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.price.PriceEvent.Background
import io.github.vaizakhter.papertrader.price.PriceEvent.Foreground
import io.github.vaizakhter.papertrader.price.PriceEvent.Lost
import io.github.vaizakhter.papertrader.price.PriceEvent.Message
import io.github.vaizakhter.papertrader.price.PriceEvent.RetryDue
import io.github.vaizakhter.papertrader.price.PriceEvent.SocketOpen
import io.github.vaizakhter.papertrader.price.PriceEvent.Timeout
import io.github.vaizakhter.papertrader.price.PriceMessage.BadPrice
import io.github.vaizakhter.papertrader.price.PriceMessage.BrokenCandle
import io.github.vaizakhter.papertrader.price.PriceMessage.GoodPrice
import io.github.vaizakhter.papertrader.price.PriceMessage.Reply
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class PriceStatesTest {
    private val oldPrice = Price(5_107_505)
    private val newPrice = Price(5_107_600)
    private val aCandle = readPriceMessage(candle(), SYMBOL)
    private val start = 60.seconds

    private val live =
        PriceMemory(PriceState.Live(oldPrice), connection = 3, lastTradeId = 100, since = start)
    private val waiting = live.copy(state = PriceState.Waiting)
    private val connecting = live.copy(state = PriceState.Connecting, lastTradeId = null)
    private val disconnected = live.copy(state = PriceState.Disconnected)
    private val stopped = live.copy(state = PriceState.Stopped)
    private val everyMemory = listOf(stopped, connecting, waiting, live, disconnected)

    private fun good(
        price: Price,
        id: Long,
        connection: Int = 3,
    ) = Message(connection, GoodPrice(price, id))

    // Copied from the table in 2.2.
    private val table =
        """
        | State | Foreground | Background | SocketOpen | GoodPrice | BadPrice | Lost | Timeout | RetryDue | Candle | OlderPrice |
        | Stopped | Connecting / Disconnected | - | - | - | - | - | - | - | - | - |
        | Connecting | - | Stopped | Waiting | - | - | Disconnected | Disconnected | - | - | - |
        | Waiting | - | Stopped | - | Live | - | Disconnected | Disconnected | - | - | - |
        | Live | - | Stopped | - | Live | Waiting | Disconnected | Disconnected | - | - | - |
        | Disconnected | - | Stopped | - | - | - | - | - | Connecting | - | - |
        """.trimIndent().lines().map {
            it.trim('|', ' ').split(" | ")
        }

    private val events =
        mapOf(
            "Foreground" to listOf(Foreground),
            "Background" to listOf(Background),
            "SocketOpen" to listOf(SocketOpen(3)),
            "GoodPrice" to listOf(good(newPrice, 101)),
            "BadPrice" to listOf(Message(3, BadPrice)),
            "Lost" to listOf(Lost(3), Message(3, PriceMessage.Lost)),
            "Timeout" to listOf(Timeout),
            "RetryDue" to listOf(RetryDue),
            "Candle" to listOf(Message(3, aCandle), Message(3, BrokenCandle)),
            "OlderPrice" to listOf(good(newPrice, 99), good(newPrice, 100)),
        )

    private val states =
        mapOf(
            "Stopped" to PriceState.Stopped,
            "Connecting" to PriceState.Connecting,
            "Waiting" to PriceState.Waiting,
            "Live" to PriceState.Live(newPrice),
            "Disconnected" to PriceState.Disconnected,
        )

    @Test
    fun `2_2 every event in every state gives the next state of the table`() {
        val names = table.first().drop(1)
        assertEquals(events.keys.toList(), names)
        for ((row, memory) in table.drop(1).zip(everyMemory)) {
            for ((name, cell) in names.zip(row.drop(1))) {
                for (event in events.getValue(name)) {
                    val now = start + if (event == Timeout) 10.seconds else 1.seconds
                    val after = next(memory, event, now)
                    val where = "${row.first()}, $event"
                    if (cell == "-") {
                        assertEquals(memory, after, where)
                    } else {
                        assertEquals(states[cell.substringBefore(" / ")], after.state, where)
                    }
                }
            }
        }
    }

    // L-20: a new start may connect once the wait has passed.
    @Test
    fun `2_2 Foreground during a wait that Binance asked for is Disconnected`() {
        val asked = stopped.copy(askedToWaitUntil = 100.seconds)

        val during = next(asked, Foreground, 99_999.milliseconds)
        val after = next(asked, Foreground, 100.seconds)

        assertEquals(PriceState.Disconnected, during.state)
        assertEquals(3, during.connection)
        assertEquals(PriceState.Connecting, after.state)
    }

    // 2.5 case 24
    @Test
    fun `2_5 case 24 the wait that Binance asked for is kept in background`() {
        val asked = disconnected.copy(askedToWaitUntil = 100.seconds)

        val back = next(next(asked, Background, 70.seconds), Foreground, 80.seconds)

        assertEquals(PriceState.Disconnected, back.state)
        assertEquals(100.seconds, back.askedToWaitUntil)
    }

    @Test
    fun `2_5 case 17 a reply changes nothing in any state`() {
        for (memory in everyMemory) {
            assertEquals(memory, next(memory, Message(3, Reply), start + 1.seconds))
        }
    }

    @Test
    fun `2_2 the 10 seconds start again on entering Connecting or Waiting or Live`() {
        val now = start + 4.seconds

        assertEquals(now, next(stopped, Foreground, now).since)
        assertEquals(now, next(disconnected, RetryDue, now).since)
        assertEquals(now, next(connecting, SocketOpen(3), now).since)
        assertEquals(now, next(waiting, good(newPrice, 101), now).since)
        assertEquals(now, next(live, Message(3, BadPrice), now).since)
    }

    @Test
    fun `L-9 each new connection has the next number and no last trade`() {
        for (after in listOf(
            next(stopped, Foreground, start),
            next(disconnected, RetryDue, start),
        )) {
            assertEquals(4, after.connection)
            assertNull(after.lastTradeId)
        }
    }

    @Test
    fun `L-9 everything from an earlier connection is ignored`() {
        val late =
            listOf(
                SocketOpen(2),
                Lost(2),
                good(newPrice, 101, connection = 2),
                Message(2, BadPrice),
                Message(2, PriceMessage.Lost),
                Message(2, aCandle),
            )

        for (memory in everyMemory) {
            for (event in late) {
                assertEquals(memory, next(memory, event, start + 1.seconds), "$event")
            }
        }
    }

    @Test
    fun `L-7 a lower trade ID is good on a new connection`() {
        val now = start + 1.seconds
        val again =
            listOf(Lost(3), RetryDue, SocketOpen(4), good(newPrice, 5, connection = 4))
                .fold(live) { memory, event -> next(memory, event, now) }

        assertEquals(newPrice, priceToTrade(again, now))
    }

    @Test
    fun `L-7 an older price after a bad one does not make it live again`() {
        val bad = next(live, Message(3, BadPrice), start + 1.seconds)

        assertEquals(bad, next(bad, good(newPrice, 99), start + 2.seconds))
        assertEquals(bad, next(bad, good(newPrice, 100), start + 2.seconds))
    }

    @Test
    fun `L-3 a price is traded on only while Live`() {
        val now = start + 1.seconds

        assertEquals(oldPrice, priceToTrade(live, now))
        for (memory in everyMemory - live) assertNull(priceToTrade(memory, now))
    }

    @Test
    fun `L-3 a price just under 10 s old allows trading and one of 10 s blocks it`() {
        assertEquals(oldPrice, priceToTrade(live, start + 9_999.milliseconds))
        assertNull(priceToTrade(live, start + 10.seconds))
        assertNull(priceToTrade(live, start + 1.hours))
    }

    @Test
    fun `L-3 a late Timeout never lets an old price through`() {
        val stillNoTimeout = next(live, Message(3, aCandle), start + 12.seconds)

        assertNull(priceToTrade(stillNoTimeout, start + 12.seconds))
    }

    @Test
    fun `2_2 a good price before a late Timeout is Live`() {
        val now = start + 12.seconds

        assertEquals(newPrice, priceToTrade(next(live, good(newPrice, 101), now), now))
    }

    @Test
    fun `L-4 a new good price restarts the 10 s`() {
        val later = next(live, good(newPrice, 101), start + 6.seconds)

        assertEquals(newPrice, priceToTrade(later, start + 15_999.milliseconds))
        assertNull(priceToTrade(later, start + 16.seconds))
    }

    @Test
    fun `L-4 the same price in a newer trade restarts the 10 s`() {
        val later = next(live, good(oldPrice, 101), start + 6.seconds)

        assertEquals(oldPrice, priceToTrade(later, start + 15_999.milliseconds))
    }

    @Test
    fun `L-4 candles and replies and older prices do not restart the 10 s`() {
        val others = listOf(aCandle, BrokenCandle, Reply, GoodPrice(newPrice, 100))

        for (message in others) {
            val later = next(live, Message(3, message), start + 6.seconds)
            assertEquals(oldPrice, priceToTrade(later, start + 9_999.milliseconds), "$message")
            assertNull(priceToTrade(later, start + 10.seconds), "$message")
        }
    }

    private fun play(vararg steps: Pair<Duration, PriceEvent>): PriceMemory =
        steps.fold(PriceMemory()) { memory, (now, event) -> next(memory, event, now) }

    private val opened = arrayOf(0.seconds to Foreground, 1.seconds to SocketOpen(1))

    @Test
    fun `2_5 cases 1 and 2 only the first good price allows trading`() {
        val before = play(*opened)
        val after = next(before, good(oldPrice, 1, connection = 1), 2.seconds)

        assertNull(priceToTrade(PriceMemory(), 0.seconds))
        assertNull(priceToTrade(before, 2.seconds))
        assertEquals(oldPrice, priceToTrade(after, 2.seconds))
    }

    @Test
    fun `2_5 cases 6 and 18 a bad price blocks until the next good one`() {
        val bad =
            play(
                *opened,
                2.seconds to good(oldPrice, 1, connection = 1),
                3.seconds to Message(1, BadPrice),
            )
        val better = next(bad, good(newPrice, 2, connection = 1), 4.seconds)

        assertNull(priceToTrade(bad, 3.seconds))
        assertEquals(newPrice, priceToTrade(better, 4.seconds))
    }

    @Test
    fun `2_5 cases 9 and 10 a lost connection blocks until a price on the new one`() {
        val lost =
            play(*opened, 2.seconds to good(oldPrice, 1, connection = 1), 3.seconds to Lost(1))
        val again = next(next(lost, RetryDue, 4.seconds), SocketOpen(2), 5.seconds)

        assertNull(priceToTrade(lost, 3.seconds))
        assertNull(priceToTrade(again, 5.seconds))
    }

    @Test
    fun `2_5 case 11 a return from background blocks until a new price`() {
        val back =
            play(
                *opened,
                2.seconds to good(oldPrice, 1, connection = 1),
                3.seconds to Background,
                4.seconds to Foreground,
                5.seconds to SocketOpen(2),
            )

        assertNull(priceToTrade(back, 5.seconds))
    }

    @Test
    fun `2_5 case 12 a price that doubles is accepted`() {
        val double = Price(2 * oldPrice.cents)

        assertEquals(double, priceToTrade(next(live, good(double, 101), start), start))
    }

    // 2.8: a late candle of an interval the user has just left leaves the price Live.
    @Test
    fun `2_5 case 16 a candle of another interval leaves the price Live`() {
        val other = Message(3, readPriceMessage(candle("1h"), SYMBOL))

        assertEquals(live, next(live, other, start + 1.seconds))
    }
}
