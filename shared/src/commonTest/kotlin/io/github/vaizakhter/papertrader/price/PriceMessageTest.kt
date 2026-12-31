package io.github.vaizakhter.papertrader.price

import io.github.vaizakhter.papertrader.money.Price
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class PriceMessageTest {
    private fun read(text: String) = readPriceMessage(text, SYMBOL)

    /** Reads a trade whose price is [price], written as text. */
    private fun readPrice(price: String) = read(trade(price = "\"$price\""))

    private fun good(cents: Long) = PriceMessage.GoodPrice(Price(cents), tradeId = 4188242299)

    private fun assertBad(vararg prices: String) {
        for (price in prices) {
            assertEquals(PriceMessage.BadPrice, readPrice(price), "price: ${price.take(60)}")
        }
    }

    // 2.8: the price is `p` and the trade ID is `a`. $51,020.36 is 5,102,036 cents.
    @Test
    fun `2_8 a trade gives its price and its trade ID`() {
        assertEquals(
            PriceMessage.GoodPrice(Price(5_102_036), tradeId = 4188242299),
            read(trade()),
        )
    }

    // 2.8 names the fields and no order, and JSON has none.
    @Test
    fun `2_8 the order of the fields does not matter`() {
        val text =
            """{ "data": {"p": "51020.36000000", "a": 4188242299, "s": "BTCUSDT",
                "e": "aggTrade"}, "stream": "btcusdt@aggTrade" }"""

        assertEquals(good(5_102_036), read(text))
    }

    // 2.8, "Exact format": extra fields are ignored.
    @Test
    fun `L-6 a field that Binance adds later does not make a price bad`() {
        val text = trade().replace("\"M\":true", "\"M\":true,\"new\":{\"p\":[\"0\"]}")

        assertEquals(good(5_102_036), read(text))
    }

    // 2.8: a successful reply. It is not a price, so ignore it. 2.5 case 17.
    @Test
    fun `2_8 a successful reply is not a price`() {
        assertEquals(PriceMessage.Reply, read(SUCCESS_REPLY))
        assertEquals(PriceMessage.Reply, read("""{"id":2,"result":null}"""))
    }

    // 2.8: a reply with an error is `Lost`.
    @Test
    fun `2_8 a recorded reply with an error is Lost`() {
        assertEquals(PriceMessage.Lost, read(ERROR_REPLY))
    }

    // 2.8, and the error messages in Binance's documentation, which have no "error" around them.
    @Test
    fun `2_8 the documented replies with an error are Lost`() {
        val replies =
            listOf(
                """{"code": 0, "msg": "Unknown property","id": 1}""",
                """{"code":3,"msg":"Invalid JSON: expected value at line 1 column 1"}""",
            )

        for (reply in replies) assertEquals(PriceMessage.Lost, read(reply), reply)
    }

    // 2.8: serverShutdown is `Lost`.
    @Test
    fun `2_8 serverShutdown is Lost`() {
        assertEquals(PriceMessage.Lost, read(SHUTDOWN))
    }

    // 2.8, "Exact format": a message from a stream the app did not ask for is a bad price.
    @Test
    fun `L-2 a price from another stream is a bad price`() {
        val streams =
            listOf(
                trade().replace("@aggTrade", "@trade"),
                trade().replace("btcusdt@", "BTCUSDT@"),
                """{"stream":"btcusdt@miniTicker","data":{"e":"24hrMiniTicker",""" +
                    """"s":"BTCUSDT","c":"51020.36000000","a":1,"p":"51020.36000000"}}""",
            )

        for (text in streams) assertEquals(PriceMessage.BadPrice, read(text), text)
    }

    // L-2: never trade on a REST price. The replies are those of /ticker/price and /klines.
    @Test
    fun `L-2 a REST reply is a bad price`() {
        val replies =
            listOf(
                """{"symbol":"BTCUSDT","price":"51020.36000000"}""",
                """[[1798727400000,"50773.97","51099.66","50750.00","51013.18","136.71896",""" +
                    """1798728299999,"6972054.92",25250,"93.45","4765230.94","0"]]""",
            )

        for (text in replies) assertEquals(PriceMessage.BadPrice, read(text), text)
    }

    // L-22: the symbol is an input.
    @Test
    fun `L-22 the trades of another symbol are read when it is asked for`() {
        assertEquals(
            PriceMessage.GoodPrice(Price(300_012), tradeId = 7),
            readPriceMessage(trade("\"3000.12000000\"", "7", symbol = "ethusdt"), "ethusdt"),
        )
    }

    // 2.8, "Exact format": a readable message from another symbol is a bad price.
    @Test
    fun `L-22 the trade of a symbol that was not asked for is a bad price`() {
        assertEquals(PriceMessage.BadPrice, read(trade(symbol = "ethusdt")))
        assertEquals(PriceMessage.BadPrice, read(trade(symbol = "xbtcusdt")))
        assertEquals(PriceMessage.BadPrice, readPriceMessage(trade(), "ethusdt"))
    }

    // C-36 and L-6: $51,075.05 is 5,107,505 cents, and only zeros follow the cents.
    @Test
    fun `L-6 zeros after the cents are good`() {
        assertEquals(good(5_107_505), readPrice("51075.05000000"))
    }

    @Test
    fun `L-6 any digit but 0 after the cents is bad`() {
        assertBad("51075.05100000", "51075.051", "51075.05000001", "51075.05900000")
    }

    // Binance's documentation also writes numbers with fewer digits: "0.001", "100".
    @Test
    fun `L-6 a price with fewer than two digits after the point is read exactly`() {
        assertEquals(good(5_107_500), readPrice("51075"))
        assertEquals(good(5_107_550), readPrice("51075.5"))
        assertEquals(good(5_107_505), readPrice("51075.05"))
    }

    // These go wrong by a cent when floating point is cut off: 1.15 * 100 is 114.99999999999999.
    @Test
    fun `2_8 prices are read exactly without floating point`() {
        assertEquals(good(115), readPrice("1.15000000"))
        assertEquals(good(1_999), readPrice("19.99000000"))
        assertEquals(good(6_553_529), readPrice("65535.29000000"))
        assertEquals(good(99_999_999), readPrice("999999.99000000"))
    }

    // The nearest floating point number to each of these is a good price.
    @Test
    fun `L-6 a digit far after the cents is still bad`() {
        assertBad("51075.050000000000000001", "1000000.000000000000000001")
    }

    // L-6: above $1,000,000 is bad, so exactly $1,000,000 is good.
    @Test
    fun `L-6 exactly one million dollars is good`() {
        assertEquals(good(100_000_000), readPrice("1000000.00000000"))
    }

    @Test
    fun `L-6 one cent above one million dollars is bad`() {
        assertBad("1000000.01000000", "1000000.01", "1000001", "2000000.00000000")
    }

    // L-6: zero is bad, so one cent is the lowest good price.
    @Test
    fun `L-6 one cent is good`() {
        assertEquals(good(1), readPrice("0.01000000"))
    }

    @Test
    fun `L-6 zero is bad`() {
        assertBad("0.00000000", "0", "0.00", "-0.00", "0.00000001", "0.00999999")
    }

    @Test
    fun `L-6 a negative price is bad`() {
        assertBad("-1", "-0.01000000", "-51075.05000000")
    }

    @Test
    fun `L-6 a price that is not a number is bad`() {
        assertBad("abc", "", " ", ".", "-", "NaN", "Infinity", "null", "51075.05abc")
        assertBad("51075.05.00", "51075..05", "51075.-5", "51075.+5", "--51075.05", "0xC783")
    }

    @Test
    fun `L-6 a price that is missing or not text is bad`() {
        assertEquals(PriceMessage.BadPrice, read(trade().replace("\"p\":", "\"other\":")))
        for (price in listOf("null", "true", "[]", "{}", "[\"51075.05\"]")) {
            assertEquals(PriceMessage.BadPrice, read(trade(price = price)), price)
        }
    }

    // 2.8, "Exact format": a price is text, never a JSON number.
    @Test
    fun `2_8 a price that is a number instead of text is bad`() {
        for (price in listOf("51075.05", "51075", "0", "-1", "1000000.01", "51075.051")) {
            assertEquals(PriceMessage.BadPrice, read(trade(price = price)), price)
        }
    }

    // The largest ones must also not use up the memory.
    @Test
    fun `2_8 a price with an exponent is bad`() {
        assertBad("5.107505e4", "5.107505E+4", "1e3", "1e7", "1e-3", "0e5", "5e-324")
        assertBad("1E+400", "1e999999999", "1e-999999999", "1e99999999999999999999")
    }

    // 2.8, "Exact format": plain digits, with or without a point and digits after it.
    @Test
    fun `2_8 a price that is not written the way Binance writes it is bad`() {
        for (price in ODD_NUMBERS) assertBad(price)
    }

    @Test
    fun `L-6 a thousand zeros after the cents are good`() {
        assertEquals(good(5_107_505), readPrice("51075.05" + "0".repeat(1_000)))
    }

    @Test
    fun `L-6 very long digits are bad`() {
        assertBad("9".repeat(1_000), "51075.05" + "0".repeat(1_000) + "1", "1" + "0".repeat(99))
    }

    // $51,075.05 plus 2^64 cents and plus 2^32 cents. Cut to 64 or 32 bits, they look good.
    @Test
    fun `L-6 a price too large for a whole number does not wrap around`() {
        assertBad("184467440737146591.21000000", "43000748.01000000")
    }

    // L-6: a message that cannot be read at all counts as a bad price.
    @Test
    fun `L-6 a message that cannot be read at all is a bad price`() {
        val messages =
            listOf("", " ", "abc", "null", "5", "\"text\"", "[]", "{}", "{", "<html></html>")

        for (text in messages) assertEquals(PriceMessage.BadPrice, read(text), text)
    }

    @Test
    fun `L-6 a trade without its data is a bad price`() {
        val data = listOf("null", "[]", "5", "\"text\"", "{}")

        for (value in data) {
            val text = """{"stream":"btcusdt@aggTrade","data":$value}"""
            assertEquals(PriceMessage.BadPrice, read(text), text)
        }
        assertEquals(PriceMessage.BadPrice, read("""{"stream":"btcusdt@aggTrade"}"""))
    }

    // Without its trade ID nobody can tell if the price is newer (L-7), so it is unreadable.
    @Test
    fun `L-6 a trade whose ID cannot be read is a bad price`() {
        assertEquals(PriceMessage.BadPrice, read(trade().replace("\"a\":", "\"other\":")))
        for (id in listOf("null", "\"abc\"", "\"\"", "true", "[]", "{}", "1.5")) {
            assertEquals(PriceMessage.BadPrice, read(trade(id = id)), id)
        }
    }

    // 2.8, "Exact format": a whole JSON number, 0 or more. Not text.
    @Test
    fun `2_8 a trade ID of 0 is read and a negative one is a bad price`() {
        assertEquals(
            PriceMessage.GoodPrice(Price(5_102_036), tradeId = 0),
            read(trade(id = "0")),
        )
        assertEquals(PriceMessage.BadPrice, read(trade(id = "-1")))
    }

    @Test
    fun `2_8 a trade ID that is not written as a whole number is a bad price`() {
        for (id in ODD_WHOLE_NUMBERS) {
            assertEquals(PriceMessage.BadPrice, read(trade(id = id)), id)
        }
    }

    // The largest trade ID that fits is 2^63 - 1. 2^53 + 1 is lost in floating point.
    @Test
    fun `L-7 huge trade IDs are read exactly`() {
        for (id in listOf(9_007_199_254_740_993, Long.MAX_VALUE)) {
            assertEquals(id, assertIs<PriceMessage.GoodPrice>(read(trade(id = "$id"))).tradeId)
        }
    }

    // 2^63, and 2^64 + 100, which is 100 when it is cut to 64 bits.
    @Test
    fun `L-6 a trade ID that does not fit is a bad price`() {
        for (id in listOf("9223372036854775808", "18446744073709551716", "9".repeat(1_000))) {
            assertEquals(PriceMessage.BadPrice, read(trade(id = id)), id.take(30))
        }
    }

    // L-8: accept large jumps. Doubling is 2.5 case 12.
    @Test
    fun `L-8 a price that doubles in one message is accepted`() {
        assertEquals(good(5_107_505), readPrice("51075.05000000"))
        assertEquals(good(10_215_010), readPrice("102150.10000000"))
    }

    @Test
    fun `L-8 a jump from the lowest to the highest price and back is accepted`() {
        assertEquals(good(1), readPrice("0.01000000"))
        assertEquals(good(100_000_000), readPrice("1000000.00000000"))
        assertEquals(good(1), readPrice("0.01000000"))
    }

    // L-7: trade 100 after trade 101 is ignored.
    @Test
    fun `L-7 an older trade is not newer`() {
        assertFalse(isNewer(tradeId = 100, last = 101))
    }

    @Test
    fun `L-7 the same trade again is not newer`() {
        assertFalse(isNewer(tradeId = 101, last = 101))
    }

    @Test
    fun `L-7 the next trade and a later one are newer`() {
        assertTrue(isNewer(tradeId = 102, last = 101))
        assertTrue(isNewer(tradeId = 5_000, last = 101))
    }

    // L-7 compares with the last trade on this connection, and a new connection has none.
    @Test
    fun `L-7 the first trade on a connection is newer`() {
        assertTrue(isNewer(tradeId = 1, last = null))
    }

    // Floating point cannot tell 2^53 and 2^53 + 1 apart.
    @Test
    fun `L-7 huge trade IDs are compared exactly`() {
        assertTrue(isNewer(tradeId = 9_007_199_254_740_993, last = 9_007_199_254_740_992))
        assertFalse(isNewer(tradeId = 9_007_199_254_740_992, last = 9_007_199_254_740_993))
        assertTrue(isNewer(tradeId = Long.MAX_VALUE, last = Long.MAX_VALUE - 1))
    }
}
