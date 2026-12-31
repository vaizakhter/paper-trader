package io.github.vaizakhter.papertrader.price

import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Satoshis
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Instant

class CandleMessageTest {
    private fun read(text: String) = readPriceMessage(text, SYMBOL)

    /** Reads a candle in which the raw JSON of [field] is [value], or missing if it is null. */
    private fun readWith(
        field: String,
        value: String?,
    ) = read(candle(changes = mapOf(field to value)))

    private fun updateWith(
        field: String,
        value: String,
    ) = assertIs<PriceMessage.Candle>(readWith(field, value)).update

    private fun assertBroken(
        field: String,
        vararg values: String?,
    ) {
        for (value in values) {
            assertEquals(
                PriceMessage.BrokenCandle,
                readWith(field, value),
                "$field: ${value?.take(60)}",
            )
        }
    }

    // 2.8, column "Live candle", read by hand from the recorded message.
    // 1,798,727,400,000 ms after 1970 is 14:30:00 UTC on 31 December 2026.
    @Test
    fun `2_8 each field of a candle ends up where the table says`() {
        val expected =
            CandleUpdate(
                interval = "15m",
                start = Instant.parse("2026-12-31T14:30:00Z"),
                open = Price(5_077_397),
                high = Price(5_109_966),
                low = Price(5_075_000),
                close = Price(5_101_318),
                volume = Satoshis(13_671_896_000),
                trades = 25_250,
                finished = false,
            )

        assertEquals(PriceMessage.Candle(expected), read(candle()))
    }

    // 2.8: `k.x` says if the candle is finished.
    @Test
    fun `2_8 a finished candle is marked finished`() {
        assertEquals(true, updateWith("x", "true").finished)
    }

    // The five time tabs of the Bitcoin screen, with Binance's names.
    @Test
    fun `2_8 every interval of the app is read`() {
        for (interval in listOf("1m", "15m", "1h", "4h", "1d")) {
            val message = assertIs<PriceMessage.Candle>(read(candle(interval)))
            assertEquals(interval, message.update.interval)
        }
    }

    // 1 satoshi is 0.00000001 BTC. 0.29 * 100,000,000 is 28,999,999.999999996 in floating point,
    // and 90,071,992.54740993 BTC is 2^53 + 1 satoshis.
    @Test
    fun `2_8 the volume is read exactly to the satoshi`() {
        assertEquals(Satoshis(1), updateWith("v", "\"0.00000001\"").volume)
        assertEquals(Satoshis(29_000_000), updateWith("v", "\"0.29000000\"").volume)
        assertEquals(
            Satoshis(9_007_199_254_740_993),
            updateWith("v", "\"90071992.54740993\"").volume,
        )
    }

    // The first update of a candle can come before its first trade.
    @Test
    fun `2_8 a candle without trades is read`() {
        val text = candle(changes = mapOf("v" to "\"0.00000000\"", "n" to "0"))

        val update = assertIs<PriceMessage.Candle>(read(text)).update

        assertEquals(Satoshis(0), update.volume)
        assertEquals(0, update.trades)
    }

    @Test
    fun `2_8 candle prices are read exactly without floating point`() {
        for (field in listOf("o", "h", "l", "c")) {
            val update = updateWith(field, "\"51075.05000000\"")
            val price =
                mapOf(
                    "o" to update.open,
                    "h" to update.high,
                    "l" to update.low,
                    "c" to update.close,
                )[field]
            assertEquals(Price(5_107_505), price, field)
        }
    }

    // L-6: a broken candle is not a bad price. It reloads the chart.
    @Test
    fun `L-6 a candle with an unreadable price is a broken candle`() {
        for (field in listOf("o", "h", "l", "c")) {
            assertBroken(field, null, "null", "\"\"", "\"abc\"", "\"NaN\"", "true", "[]", "{}")
        }
    }

    /** A candle with the same [price] four times, but with [value] in [field]. */
    private fun flat(
        price: String,
        field: String = "o",
        value: String = price,
    ): PriceMessage {
        val prices = listOf("o", "h", "l", "c").associateWith { "\"$price\"" }
        return read(candle(changes = prices + (field to "\"$value\"")))
    }

    private fun assertFlat(
        cents: Long,
        message: PriceMessage,
    ) {
        val update = assertIs<PriceMessage.Candle>(message).update
        val prices = listOf(update.open, update.high, update.low, update.close)
        assertEquals(List(4) { Price(cents) }, prices)
    }

    // 2.8, "Exact format": the limits of L-6 are more than $0 and at most $1,000,000. All four
    // prices are the same, so a high equal to its low is not broken.
    @Test
    fun `2_8 a candle at the lowest or highest good price is read`() {
        assertFlat(1, flat("0.01000000"))
        assertFlat(100_000_000, flat("1000000.00000000"))
    }

    @Test
    fun `2_8 a candle with a price above one million dollars is a broken candle`() {
        for (field in listOf("o", "h", "l", "c")) {
            val message = flat("1000000.00000000", field, "1000000.01000000")
            assertEquals(PriceMessage.BrokenCandle, message, field)
        }
    }

    @Test
    fun `2_8 a candle with a price of zero or less is a broken candle`() {
        for (field in listOf("o", "h", "l", "c")) {
            for (value in listOf("0.00000000", "-0.01000000")) {
                val message = flat("0.01000000", field, value)
                assertEquals(PriceMessage.BrokenCandle, message, "$field: $value")
            }
        }
    }

    // L-6: a digit other than 0 after the cents is bad. The others do not fit in 64 bits.
    @Test
    fun `2_8 a candle price that whole cents cannot hold is a broken candle`() {
        for (field in listOf("o", "h", "l", "c")) {
            assertBroken(field, "\"51075.05100000\"", "\"${"9".repeat(1_000)}\"")
            assertBroken(field, "\"184467440737146591.21000000\"")
        }
    }

    // 2.8, "Exact format": broken if its high is below its low. The recorded low is $50,750.00.
    @Test
    fun `2_8 a candle with its high one cent below its low is a broken candle`() {
        assertBroken("h", "\"50749.99000000\"")
    }

    @Test
    fun `2_8 a candle with its high equal to its low is read`() {
        assertFlat(5_075_000, flat("50750.00000000"))
    }

    // 2.8, "Exact format": prices and volumes are text of plain digits, never JSON numbers.
    @Test
    fun `2_8 a candle number that is not written the way Binance writes it is broken`() {
        for (field in listOf("o", "h", "l", "c", "v")) {
            for (number in ODD_NUMBERS + "5.107505e4") assertBroken(field, "\"$number\"")
            assertBroken(field, "51075.05", "51075")
        }
    }

    // The volume has no upper limit but the 64 bits. 0 is tested with the candle without trades.
    @Test
    fun `2_8 a candle with a negative volume is a broken candle`() {
        assertBroken("v", "\"-0.00000001\"", "\"-1\"")
    }

    // 2.8, "Exact format": a whole JSON number, 0 or more. Not text.
    @Test
    fun `2_8 a candle start and number of trades that are not whole numbers are broken`() {
        for (field in listOf("t", "n")) {
            for (number in ODD_WHOLE_NUMBERS + "-1") assertBroken(field, number)
        }
    }

    @Test
    fun `2_8 a candle that starts at 0 is read`() {
        assertEquals(Instant.parse("1970-01-01T00:00:00Z"), updateWith("t", "0").start)
    }

    // 2.8, "Exact format": the interval is `k.i`, and it must be the one in the stream name.
    @Test
    fun `2_8 a candle whose interval is not that of its stream is a broken candle`() {
        assertBroken("i", null, "null", "\"\"", "\"1h\"", "\"5m\"", "\"15M\"", "15", "[]")
        val otherStream = candle("1m", changes = mapOf("i" to "\"15m\""))
        assertEquals(PriceMessage.BrokenCandle, read(otherStream))
    }

    // 2.8, "Exact format": extra fields are ignored.
    @Test
    fun `2_8 a field that Binance adds later does not break a candle`() {
        assertEquals(read(candle()), readWith("new", "{\"o\":[0]}"))
    }

    // A volume is whole satoshis (F-13). The last value is 2^64 satoshis more than 1 BTC.
    @Test
    fun `L-6 a candle with an unreadable volume is a broken candle`() {
        assertBroken("v", null, "null", "\"\"", "\"abc\"", "\"NaN\"", "true", "[]", "{}")
        assertBroken("v", "\"1.000000001\"", "\"${"9".repeat(1_000)}\"")
        assertBroken("v", "\"184467440738.09551616\"")
    }

    @Test
    fun `L-6 a candle with an unreadable start is a broken candle`() {
        assertBroken("t", null, "null", "\"abc\"", "true", "[]", "{}", "1.5", "9".repeat(30))
    }

    @Test
    fun `L-6 a candle with an unreadable number of trades is a broken candle`() {
        assertBroken("n", null, "null", "\"abc\"", "true", "[]", "{}", "1.5", "9".repeat(30))
    }

    @Test
    fun `L-6 a candle that does not say if it is finished is a broken candle`() {
        assertBroken("x", null, "null", "\"abc\"", "5", "[]", "{}")
        // 2.8, "Exact format": `true` or `false`, not text.
        assertBroken("x", "\"true\"", "\"false\"", "TRUE", "1", "0")
    }

    @Test
    fun `L-6 a candle message without its candle is a broken candle`() {
        val start = """{"stream":"btcusdt@kline_15m","data":{"e":"kline","s":"BTCUSDT""""

        for (rest in listOf("}}", ""","k":null}}""", ""","k":{}}}""", ""","k":[]}}""")) {
            assertEquals(PriceMessage.BrokenCandle, read(start + rest), rest)
        }
        for (rest in listOf("}", ""","data":null}""", ""","data":[]}""", ""","data":{}}""")) {
            val text = """{"stream":"btcusdt@kline_15m"$rest"""
            assertEquals(PriceMessage.BrokenCandle, read(text), text)
        }
    }

    // L-22: the symbol is an input.
    @Test
    fun `L-22 the candles of another symbol are read when it is asked for`() {
        val message = readPriceMessage(candle(symbol = "ethusdt"), "ethusdt")

        assertEquals(Price(5_077_397), assertIs<PriceMessage.Candle>(message).update.open)
    }

    // 2.8, "Exact format": a readable message from another symbol is a bad price.
    @Test
    fun `L-22 the candle of a symbol that was not asked for is a bad price`() {
        assertEquals(PriceMessage.BadPrice, read(candle(symbol = "ethusdt")))
        assertEquals(PriceMessage.BadPrice, readPriceMessage(candle(), "ethusdt"))
    }
}
