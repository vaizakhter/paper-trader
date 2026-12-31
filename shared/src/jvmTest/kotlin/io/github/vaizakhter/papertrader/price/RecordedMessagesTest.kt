package io.github.vaizakhter.papertrader.price

import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Satoshis
import java.io.File
import java.util.zip.GZIPInputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/** Real Binance messages. `testdata/README.md` says how they were recorded. */
class RecordedMessagesTest {
    private val trades = messages.filter { "@aggTrade" in it }
    private val candles = messages.filter { "@kline_" in it }

    // The expected values are cut out of the recorded text without reading it as JSON.
    private fun textOf(
        line: String,
        field: String,
    ) = assertNotNull(Regex(""""$field":"?([^",}]*)""").find(line), line).groupValues[1]

    /** The number in [field] without its point. Binance always sends eight digits after it. */
    private fun digitsOf(
        line: String,
        field: String,
    ) = textOf(line, field)
        .also { assertEquals(9, it.length - it.indexOf('.'), line) }
        .replace(".", "")
        .toLong()

    private fun priceOf(
        line: String,
        field: String,
    ) = Price(digitsOf(line, field).also { assertEquals(0, it % 1_000_000, line) } / 1_000_000)

    @Test
    fun `2_8 the recording has trades and candles and nothing else`() {
        assertTrue(trades.isNotEmpty())
        assertTrue(candles.isNotEmpty())
        assertEquals(messages.size, trades.size + candles.size)
    }

    @Test
    fun `2_8 every recorded trade is read exactly`() {
        for (line in trades) {
            val expected =
                PriceMessage.GoodPrice(priceOf(line, "p"), tradeId = textOf(line, "a").toLong())

            assertEquals(expected, readPriceMessage(line, SYMBOL), line)
        }
    }

    @Test
    fun `2_8 every recorded candle is read exactly`() {
        for (line in candles) {
            val expected =
                CandleUpdate(
                    interval = textOf(line, "i"),
                    start = Instant.fromEpochMilliseconds(textOf(line, "t").toLong()),
                    open = priceOf(line, "o"),
                    high = priceOf(line, "h"),
                    low = priceOf(line, "l"),
                    close = priceOf(line, "c"),
                    volume = Satoshis(digitsOf(line, "v")),
                    trades = textOf(line, "n").toLong(),
                    finished = textOf(line, "x") == "true",
                )

            assertEquals(PriceMessage.Candle(expected), readPriceMessage(line, SYMBOL), line)
        }
    }

    // 2.8, "Other messages on this connection".
    @Test
    fun `2_8 every recorded reply is a success or Lost`() {
        val replies = File("../testdata/binance-replies-2026-12-31.txt").readLines()

        val read = replies.map { readPriceMessage(it, SYMBOL) }

        val success = PriceMessage.Reply
        assertEquals(listOf(success, success, PriceMessage.Lost), read)
    }

    private companion object {
        val messages: List<String> =
            GZIPInputStream(File("../testdata/binance-messages-2026-12-31.txt.gz").inputStream())
                .bufferedReader()
                .readLines()
    }
}
