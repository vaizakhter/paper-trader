package io.github.vaizakhter.papertrader.price

import io.github.vaizakhter.papertrader.price.PriceEvent.Message
import io.github.vaizakhter.papertrader.price.PriceMessage.BadPrice
import io.github.vaizakhter.papertrader.price.PriceMessage.GoodPrice
import java.io.File
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class PriceRulesTest {
    private val seed = Random.nextLong()

    init {
        println("LT-2 and LT-3 seed: $seed")
    }

    @Test
    fun `LT-2 the rules of 2_6 hold after every event of 20,000 random sequences`() {
        assertNull(brokenRule(seed, sequences = 20_000))
    }

    private val bugsInNext: Map<String, Next> =
        mapOf(
            "L-4 a candle restarts the 10 s" to { memory, event, now ->
                val after = next(memory, event, now)
                val isCandle = event is Message && event.message is PriceMessage.Candle
                if (isCandle) after.copy(since = now) else after
            },
            "L-4 an older price restarts the 10 s" to { memory, event, now ->
                val after = next(memory, event, now)
                val isPrice = event is Message && event.message is GoodPrice
                if (isPrice && event.connection == memory.connection) {
                    after.copy(since = now)
                } else {
                    after
                }
            },
            "L-4 a new price does not restart the 10 s" to { memory, event, now ->
                val after = next(memory, event, now)
                val bothLive = memory.state is PriceState.Live && after.state is PriceState.Live
                if (bothLive) after.copy(since = memory.since) else after
            },
            "L-5 a lost connection is ignored" to { memory, event, now ->
                if (event is PriceEvent.Lost) memory else next(memory, event, now)
            },
            "L-5 a Lost message is ignored" to { memory, event, now ->
                val isLost = event is Message && event.message == PriceMessage.Lost
                if (isLost) memory else next(memory, event, now)
            },
            "L-6 a bad price is ignored" to { memory, event, now ->
                val isBad = event is Message && event.message == BadPrice
                if (isBad) memory else next(memory, event, now)
            },
            "L-6 a broken candle is a bad price" to { memory, event, now ->
                val isBroken = event is Message && event.message == PriceMessage.BrokenCandle
                next(memory, if (isBroken) event.copy(message = BadPrice) else event, now)
            },
            "L-7 an older price is accepted" to { memory, event, now ->
                next(memory.copy(lastTradeId = null), event, now)
            },
            "L-7 the same trade is accepted again" to { memory, event, now ->
                next(memory.copy(lastTradeId = memory.lastTradeId?.minus(1)), event, now)
            },
            "L-7 the last trade is kept on a new connection" to { memory, event, now ->
                val after = next(memory, event, now)
                if (after.lastTradeId == null) {
                    after.copy(lastTradeId = memory.lastTradeId)
                } else {
                    after
                }
            },
            "L-7 a bad price forgets the last trade" to { memory, event, now ->
                val after = next(memory, event, now)
                val isBad = event is Message && event.message == BadPrice
                if (isBad) after.copy(lastTradeId = null) else after
            },
            "L-8 a price that doubles is refused" to { memory, event, now ->
                val old = (memory.state as? PriceState.Live)?.price?.cents
                val new = ((event as? Message)?.message as? GoodPrice)?.price?.cents
                val doubles = old != null && new != null && new >= 2 * old
                if (doubles) memory else next(memory, event, now)
            },
            "L-9 an old connection's message is read" to { memory, event, now ->
                next(
                    memory,
                    if (event is Message) event.copy(connection = memory.connection) else event,
                    now,
                )
            },
            "L-9 an old connection's loss counts" to { memory, event, now ->
                val isLost = event is PriceEvent.Lost
                next(memory, if (isLost) PriceEvent.Lost(memory.connection) else event, now)
            },
            "L-9 a new connection keeps the old number" to { memory, event, now ->
                next(memory, event, now).copy(connection = 1)
            },
            "2.2 background leaves the price Live" to { memory, event, now ->
                val isBackground = event == PriceEvent.Background
                if (isBackground) memory else next(memory, event, now)
            },
            "2.6 a retry does nothing" to { memory, event, now ->
                if (event == PriceEvent.RetryDue) memory else next(memory, event, now)
            },
        )

    private val bugsInPriceToTrade: Map<String, PriceToTrade> =
        mapOf(
            "L-3 the age is not checked" to { memory, _ ->
                (memory.state as? PriceState.Live)?.price
            },
            "L-3 exactly 10 s is allowed" to { memory, now ->
                priceToTrade(memory, now - 1.milliseconds)
            },
            "L-3 9.999 s is blocked" to { memory, now ->
                priceToTrade(memory, now + 1.milliseconds)
            },
            "L-3 9 s is the limit" to { memory, now -> priceToTrade(memory, now + 1.seconds) },
        )

    @Test
    fun `LT-3 every bug planted in the states is caught`() {
        for ((bug, next) in bugsInNext) {
            assertNotNull(brokenRule(seed, 20_000, next = next), "Seed $seed: $bug")
        }
    }

    @Test
    fun `LT-3 every bug planted in the 10 s check is caught`() {
        for ((bug, priceToTrade) in bugsInPriceToTrade) {
            val broken = brokenRule(seed, 20_000, priceToTrade = priceToTrade)
            assertNotNull(broken, "Seed $seed: $bug")
        }
    }

    // L-10: the phone's clock is Kotlin's `Clock`, Java's `currentTimeMillis` and Apple's `NSDate`.
    @Test
    fun `L-10 the price part never reads the phone's clock`() {
        val phoneClock = Regex("""\bClock\b|currentTimeMillis|\bNSDate\b""")
        val code =
            File("src").walkTopDown().filter {
                it.extension == "kt" && it.path.contains(Regex("""src/\w+Main/.*/price/"""))
            }

        assertEquals(
            emptyList(),
            code.filter { phoneClock.containsMatchIn(it.readText()) }.toList(),
        )
    }
}
