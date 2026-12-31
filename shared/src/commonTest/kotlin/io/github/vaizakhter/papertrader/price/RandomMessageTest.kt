package io.github.vaizakhter.papertrader.price

import io.github.vaizakhter.papertrader.money.Price
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.fail

class RandomMessageTest {
    private val samples = listOf(trade(), candle(), SUCCESS_REPLY, ERROR_REPLY, SHUTDOWN)

    // To repeat a failed run, put its printed seed here.
    private val seed = Random.nextLong()

    init {
        println("LT-5 seed: $seed")
    }

    /** Reads [text], and fails with the seed if that throws or gives a value that 2.8 or L-6 forbids. */
    private fun read(text: String): PriceMessage {
        val message =
            try {
                readPriceMessage(text, SYMBOL)
            } catch (error: Throwable) {
                fail("Seed $seed: ${error::class.simpleName} for ${text.take(500)}", error)
            }
        // L-6: more than $0 and at most $1,000,000.
        if (message is PriceMessage.GoodPrice && message.price.cents !in 1..100_000_000) {
            fail("Seed $seed: $message is not a good price, from ${text.take(500)}")
        }
        if (message is PriceMessage.Candle && !isWhole(message.update)) {
            fail("Seed $seed: $message is broken, from ${text.take(500)}")
        }
        return message
    }

    // 2.8, "Exact format": what is always true for a live candle that is not broken.
    private fun isWhole(update: CandleUpdate): Boolean {
        val prices = listOf(update.open, update.high, update.low, update.close)
        return prices.all { it.cents in 1..100_000_000 } &&
            update.high.cents >= update.low.cents &&
            update.volume.value >= 0 &&
            update.trades >= 0
    }

    // L-6: a message that cannot be read at all is a bad price, also when it was a candle.
    @Test
    fun `LT-5 every message that is cut off is a bad price`() {
        for (sample in samples) {
            for (length in sample.indices) {
                val text = sample.take(length)
                assertEquals(PriceMessage.BadPrice, read(text), text)
            }
        }
    }

    @Test
    fun `LT-5 a message with more text behind it is a bad price`() {
        for (sample in samples) {
            for (rest in listOf("}", "x", sample)) {
                assertEquals(PriceMessage.BadPrice, read(sample + rest), sample + rest)
            }
        }
    }

    @Test
    fun `LT-5 a huge message does not crash`() {
        val million = 1_000_000

        assertEquals(PriceMessage.BadPrice, read("x".repeat(5 * million)))
        assertEquals(PriceMessage.BadPrice, read(trade("\"${"9".repeat(5 * million)}\"")))
        assertEquals(PriceMessage.BadPrice, read(trade(id = "9".repeat(million))))
        assertEquals(PriceMessage.BadPrice, read("[" + "0,".repeat(million) + "0]"))
    }

    // A reader that calls itself for each level runs out of stack here, and on an iPhone no `catch`
    // can stop that.
    @Test
    fun `LT-5 a message with very many levels does not crash`() {
        val levels = 100_000

        assertEquals(PriceMessage.BadPrice, read("[".repeat(levels)))
        assertEquals(PriceMessage.BadPrice, read("[".repeat(levels) + "]".repeat(levels)))
        assertEquals(PriceMessage.BadPrice, read("{\"a\":".repeat(levels)))
        assertEquals(
            PriceMessage.BadPrice,
            read(trade(price = "[".repeat(levels) + "]".repeat(levels))),
        )
    }

    @Test
    fun `LT-5 messages with random damage never crash`() {
        val random = Random(seed)

        repeat(50_000) {
            var text = samples.random(random)
            repeat(random.nextInt(1, 5)) { text = damage(text, random) }
            read(text)
        }
    }

    @Test
    fun `LT-5 random text never crashes`() {
        val random = Random(seed)

        repeat(20_000) {
            read(randomText(random, random.nextInt(200)))
        }
    }

    @Test
    fun `LT-5 random JSON never crashes`() {
        val random = Random(seed)

        repeat(50_000) {
            read(randomJson(random, depth = 5))
        }
    }

    // The expected answer comes from how the text was made: whole cents, then more digits.
    @Test
    fun `LT-5 random prices are exact or bad`() {
        val random = Random(seed)

        repeat(50_000) {
            val limit = listOf(10L, 10_000L, 100_000_010L, 10_000_000_000L).random(random)
            val cents = random.nextLong(limit)
            val rest = listOf("", "0", "000000", "000001", "100000", "5").random(random)
            val dollars = "${cents / 100}.${(cents % 100).toString().padStart(2, '0')}"
            val isGood = cents in 1..100_000_000 && rest.all { it == '0' }
            val expected =
                if (isGood) PriceMessage.GoodPrice(Price(cents), 5) else PriceMessage.BadPrice

            val text = trade(price = "\"$dollars$rest\"", id = "5")
            assertEquals(expected, read(text), "Seed $seed: $dollars$rest")
        }
    }

    private fun damage(
        text: String,
        random: Random,
    ): String {
        val from = random.nextInt(text.length + 1)
        val to = random.nextInt(from, minOf(text.length, from + 20) + 1)
        val new =
            when (random.nextInt(5)) {
                0 -> ""
                1 -> randomText(random, random.nextInt(1, 5))
                2 -> randomJson(random, depth = 2)
                3 -> text.substring(from, to).repeat(2)
                else -> samples.random(random).drop(random.nextInt(20)).take(random.nextInt(50))
            }
        return text.replaceRange(from, to, new)
    }

    private fun randomText(
        random: Random,
        length: Int,
    ): String {
        val json = "{}[]\",:.-+eE0123456789 \\untrfals\n"
        return buildString {
            repeat(length) {
                val any = random.nextInt(4) == 0
                append(if (any) random.nextInt(0x10000).toChar() else json.random(random))
            }
        }
    }

    /** Correct JSON that uses Binance's names, but with any value in any place. */
    private fun randomJson(
        random: Random,
        depth: Int,
    ): String {
        fun inside() = List(random.nextInt(6)) { randomJson(random, depth - 1) }
        return when (random.nextInt(if (depth == 0) 1 else 4)) {
            0 -> values.random(random)
            1 -> inside().joinToString(",", "[", "]")
            else -> inside().joinToString(",", "{", "}") { "\"${names.random(random)}\":$it" }
        }
    }

    private val names =
        listOf("stream", "data", "e", "s", "a", "p", "k", "t", "i", "o", "h", "l", "c", "v") +
            listOf("n", "x", "result", "id", "error", "code", "msg")

    private val values =
        listOf("null", "true", "false", "0", "-1", "1.5", "1e999", "9223372036854775808") +
            listOf("\"\"", "\"abc\"", "\"51075.05\"", "\"-1\"", "\"1e999999999\"", "\"15m\"") +
            listOf("\"btcusdt@aggTrade\"", "\"btcusdt@kline_15m\"", "\"!serverShutdown\"") +
            listOf("\"aggTrade\"", "\"kline\"", "\"serverShutdown\"", "\"BTCUSDT\"")
}
