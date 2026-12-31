package io.github.vaizakhter.papertrader.price

import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Satoshis
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertIsNot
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

    // A price is whole cents (F-13), so a finer or larger one does not fit and cannot be read.
    @Test
    fun `L-6 a candle price that whole cents cannot hold is a broken candle`() {
        for (field in listOf("o", "h", "l", "c")) {
            assertBroken(field, "\"51075.05100000\"", "\"${"9".repeat(1_000)}\"")
            assertBroken(field, "\"184467440737146591.21000000\"")
        }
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
    }

    @Test
    fun `L-6 a candle message without its candle is a broken candle`() {
        val start = """{"stream":"btcusdt@kline_15m","data":{"e":"kline","s":"BTCUSDT""""

        for (rest in listOf("}}", ""","k":null}}""", ""","k":{}}}""", ""","k":[]}}""")) {
            assertEquals(PriceMessage.BrokenCandle, read(start + rest), rest)
        }
    }

    // L-22: the symbol is an input.
    @Test
    fun `L-22 the candles of another symbol are read when it is asked for`() {
        val message = readPriceMessage(candle(symbol = "ethusdt"), "ethusdt")

        assertEquals(Price(5_077_397), assertIs<PriceMessage.Candle>(message).update.open)
    }

    @Test
    fun `L-22 the candle of a symbol that was not asked for is never used`() {
        assertIsNot<PriceMessage.Candle>(read(candle(symbol = "ethusdt")))
    }
}
