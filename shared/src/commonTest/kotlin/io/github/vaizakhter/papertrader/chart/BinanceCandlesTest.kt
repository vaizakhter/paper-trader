package io.github.vaizakhter.papertrader.chart

import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Satoshis
import io.github.vaizakhter.papertrader.price.CandleUpdate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.time.Instant

// 1,798,727,400,000 ms after 1970 is 14:30:00 UTC on 31 December 2026.
private const val START = 1_798_727_400_000L
private const val INTERVAL_MS = 900_000L

class BinanceCandlesTest {
    // 2.8 and C-1: GET /api/v3/klines, symbol BTCUSDT, the interval and limit=300.
    @Test
    fun `2_8 the REST address uses the main host and BTCUSDT and the interval and limit 300`() {
        assertEquals(
            "https://data-api.binance.vision/api/v3/klines" +
                "?symbol=BTCUSDT&interval=15m&limit=300",
            klinesAddress("BTCUSDT", "15m"),
        )
    }

    // 2.8: the backup REST host also serves /api/v3/klines.
    @Test
    fun `2_8 the backup REST address uses api binance com`() {
        assertEquals(
            "https://api.binance.com/api/v3/klines?symbol=BTCUSDT&interval=1h&limit=300",
            klinesAddress("BTCUSDT", "1h", onBackup = true),
        )
    }

    @Test
    fun `2_8 the REST address uses every interval of the app`() {
        for (interval in listOf("1m", "15m", "1h", "4h", "1d")) {
            assertEquals(
                "https://data-api.binance.vision/api/v3/klines" +
                    "?symbol=BTCUSDT&interval=$interval&limit=300",
                klinesAddress("BTCUSDT", interval),
                interval,
            )
        }
    }

    // 2.8, column "REST candle": positions 0, 1 to 4, 5 and 8. A single row is the last one.
    @Test
    fun `2_8 each REST field position ends up where the table says`() {
        assertEquals(
            listOf(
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
                ),
            ),
            readKlines(reply(row()), "15m"),
        )
    }

    // These differ by a cent or a satoshi when floating point cuts them off.
    @Test
    fun `2_8 REST prices and volume are read exactly without floating point`() {
        val text =
            reply(
                row(
                    open = "\"19.99000000\"",
                    high = "\"999999.99000000\"",
                    low = "\"1.15000000\"",
                    close = "\"65535.29000000\"",
                    volume = "\"90071992.54740993\"",
                ),
            )

        val candle = assertNotNull(readKlines(text, "15m")).single()

        assertEquals(
            listOf(
                Price(1_999),
                Price(99_999_999),
                Price(115),
                Price(6_553_529),
            ),
            listOf(candle.open, candle.high, candle.low, candle.close),
        )
        assertEquals(Satoshis(9_007_199_254_740_993), candle.volume)
    }

    @Test
    fun `2_8 REST volume is read to the satoshi`() {
        val cases =
            mapOf(
                "0.00000001" to 1L,
                "0.29000000" to 29_000_000L,
                "100" to 10_000_000_000L,
                "5.107505" to 510_750_500L,
            )

        for ((text, satoshis) in cases) {
            val candle =
                assertNotNull(readKlines(reply(row(volume = "\"$text\"")), "15m")).single()

            assertEquals(Satoshis(satoshis), candle.volume, text)
        }
    }

    // 2.8, "Exact format": high must not be below low. The recorded low is $50,750.00.
    @Test
    fun `C_14 a REST candle with its high one cent below its low rejects the reply`() {
        assertEquals(
            null,
            readKlines(reply(row(high = "\"50749.99000000\"")), "15m"),
        )
    }

    @Test
    fun `2_8 a REST candle with its high equal to its low is read`() {
        val text =
            reply(
                row(
                    open = "\"50750.00000000\"",
                    high = "\"50750.00000000\"",
                    low = "\"50750.00000000\"",
                    close = "\"50750.00000000\"",
                ),
            )

        val candle = assertNotNull(readKlines(text, "15m")).single()

        assertEquals(Price(5_075_000), candle.high)
        assertEquals(Price(5_075_000), candle.low)
    }

    @Test
    fun `C_14 one REST candle with a high below its low among 300 rejects the whole reply`() {
        val rows =
            List(300) { index ->
                val start = "${START + index * INTERVAL_MS}"
                if (index == 150) {
                    row(start = start, high = "\"50749.99000000\"")
                } else {
                    row(start = start)
                }
            }

        assertEquals(null, readKlines(reply(rows), "15m"))
    }

    // C-14: an empty reply is rejected.
    @Test
    fun `C_14 an empty REST reply is rejected`() {
        assertEquals(null, readKlines("[]", "15m"))
    }

    @Test
    fun `C_14 an unreadable REST reply is rejected whole`() {
        val texts =
            listOf(
                "",
                "not json",
                "[",
                "{}",
                "[1]",
                "[[]]",
                reply(row(), "[1]"),
                reply(row(), "not json"),
                reply(
                    "[1798727400000,\"50773.97\",\"51099.66\",\"50750.00\"," +
                        "\"51013.18\",\"136.71896\",1798728299999,\"6972054.92\"]",
                ),
            )

        for (text in texts) assertEquals(null, readKlines(text, "15m"), text)
    }

    @Test
    fun `C_14 REST candles that are out of order reject the whole reply`() {
        val first = row(start = "$START")
        val second = row(start = "${START + INTERVAL_MS}")

        assertEquals(null, readKlines(reply(second, first), "15m"))
        assertEquals(
            null,
            readKlines(reply(first, row(start = "${START - INTERVAL_MS}")), "15m"),
        )
    }

    @Test
    fun `C_14 a repeated REST candle rejects the whole reply`() {
        val rows =
            listOf(
                row(start = "$START"),
                row(start = "${START + INTERVAL_MS}"),
                row(start = "${START + INTERVAL_MS}"),
                row(start = "${START + 2 * INTERVAL_MS}"),
            )

        assertEquals(null, readKlines(reply(rows), "15m"))
    }

    // C-10: Binance itself can have no candle for a time.
    @Test
    fun `C_10 a REST reply with a missing candle is accepted`() {
        val rows =
            listOf(
                row(start = "$START"),
                row(start = "${START + 2 * INTERVAL_MS}"),
            )

        val candles = assertNotNull(readKlines(reply(rows), "15m"))

        assertEquals(
            listOf(START, START + 2 * INTERVAL_MS),
            candles.map { it.start.toEpochMilliseconds() },
        )
        assertEquals(listOf(true, false), candles.map { it.finished })
    }

    // 3.9: the last candle in a REST reply is not finished.
    @Test
    fun `3_9 the last REST candle is not finished and the earlier ones are`() {
        val rows = List(3) { index -> row(start = "${START + index * INTERVAL_MS}") }

        val candles = assertNotNull(readKlines(reply(rows), "15m"))

        assertEquals(listOf(true, true, false), candles.map { it.finished })
        assertEquals(
            listOf(
                Instant.parse("2026-12-31T14:30:00Z"),
                Instant.parse("2026-12-31T14:45:00Z"),
                Instant.parse("2026-12-31T15:00:00Z"),
            ),
            candles.map { it.start },
        )
    }

    // 2.8, "Exact format": extra fields are ignored.
    @Test
    fun `2_8 extra REST fields are ignored`() {
        val plain = readKlines(reply(row()), "15m")
        val extra = readKlines(reply(row(extra = ",\"new\",{\"x\":[1]}")), "15m")

        assertEquals(plain, extra)
    }

    @Test
    fun `2_8 a REST candle with zero volume and trades is read`() {
        val text = reply(row(volume = "\"0.00000000\"", trades = "0"))

        val candle = assertNotNull(readKlines(text, "15m")).single()

        assertEquals(Satoshis(0), candle.volume)
        assertEquals(0, candle.trades)
    }

    // 2.8 and L-6: the lowest good price is $0.01 and the highest is $1,000,000.00.
    @Test
    fun `2_8 REST prices at the limits of 2_8 are read`() {
        val text =
            reply(
                row(
                    open = "\"0.01000000\"",
                    high = "\"1000000.00000000\"",
                    low = "\"0.01000000\"",
                    close = "\"1000000.00000000\"",
                ),
            )

        val candle = assertNotNull(readKlines(text, "15m")).single()

        assertEquals(Price(100_000_000), candle.high)
        assertEquals(Price(1), candle.low)
    }

    @Test
    fun `2_8 REST prices of zero or negative or above one million reject the reply`() {
        val rows =
            listOf(
                row(high = "\"1000000.01000000\""),
                row(open = "\"1000000.01000000\""),
                row(open = "\"0.00000000\""),
                row(low = "\"0.00000000\""),
                row(close = "\"-0.01000000\""),
            )

        for (text in rows) assertEquals(null, readKlines(reply(text), "15m"), text)
    }

    @Test
    fun `2_8 REST numbers not written the way Binance writes them reject the reply`() {
        val badRows =
            listOf(
                row(open = "50773.97"),
                row(high = "51099.66"),
                row(low = "50750.00"),
                row(close = "51013.18"),
                row(volume = "136.71896"),
                row(open = "\"5.077397e4\""),
                row(open = "\"+50773.97\""),
                row(open = "\"050773.97\""),
                row(open = "\"51,075.05\""),
                row(open = "\" 50773.97\""),
                row(open = "\"50773.97 \""),
                row(open = "\"50773.\""),
                row(open = "\".97\""),
                row(open = "\"\u0665\u0661\u0660\u0667\u0665.\u0660\u0665\""),
                row(open = "\"50773.05000001\""),
                row(volume = "\"1.000000001\""),
                row(volume = "\"-0.00000001\""),
                row(volume = "\"184467440738.09551616\""),
            )

        for (text in badRows) assertEquals(null, readKlines(reply(text), "15m"), text)
    }

    // 2.8, "Exact format": a whole JSON number, 0 or more. Not text.
    @Test
    fun `2_8 REST start and number of trades must be whole JSON numbers`() {
        val rows =
            listOf(
                row(start = "\"$START\""),
                row(start = "$START.0"),
                row(start = "-1"),
                row(trades = "\"25250\""),
                row(trades = "25250.0"),
                row(trades = "25250.5"),
                row(trades = "-1"),
                row(trades = "1e3"),
                row(trades = "+123"),
            )

        for (text in rows) assertEquals(null, readKlines(reply(text), "15m"), text)
    }

    @Test
    fun `2_8 a REST candle that starts at 0 is read`() {
        val candle = assertNotNull(readKlines(reply(row(start = "0")), "15m")).single()

        assertEquals(Instant.parse("1970-01-01T00:00:00Z"), candle.start)
    }

    @Test
    fun `2_8 every interval of the app is read from a REST reply`() {
        for (interval in listOf("1m", "15m", "1h", "4h", "1d")) {
            val candle = assertNotNull(readKlines(reply(row()), interval)).single()

            assertEquals(interval, candle.interval, interval)
            assertEquals(
                CandleUpdate(
                    interval = interval,
                    start = Instant.parse("2026-12-31T14:30:00Z"),
                    open = Price(5_077_397),
                    high = Price(5_109_966),
                    low = Price(5_075_000),
                    close = Price(5_101_318),
                    volume = Satoshis(13_671_896_000),
                    trades = 25_250,
                    finished = false,
                ),
                candle,
                interval,
            )
        }
    }

    private fun row(
        start: String = START.toString(),
        open: String = "\"50773.97000000\"",
        high: String = "\"51099.66000000\"",
        low: String = "\"50750.00000000\"",
        close: String = "\"51013.18000000\"",
        volume: String = "\"136.71896000\"",
        trades: String = "25250",
        extra: String = "",
    ): String =
        "[$start,$open,$high,$low,$close,$volume,1798728299999," +
            "\"6972054.92\",$trades,\"93.45\",\"4765230.94\",\"0\"$extra]"

    private fun reply(vararg rows: String): String = reply(rows.toList())

    private fun reply(rows: List<String>): String = rows.joinToString(",", "[", "]")
}
