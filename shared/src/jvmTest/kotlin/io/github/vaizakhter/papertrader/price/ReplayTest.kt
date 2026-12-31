package io.github.vaizakhter.papertrader.price

import io.github.vaizakhter.papertrader.money.Price
import java.io.File
import java.util.zip.GZIPInputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

class ReplayTest {
    private val recording =
        GZIPInputStream(File("../testdata/binance-messages-2026-12-31.txt.gz").inputStream())
            .bufferedReader()
            .readLines()

    private fun textOf(
        line: String,
        field: String,
    ) = assertNotNull(Regex(""""$field":"?([^",}]*)""").find(line), line).groupValues[1]

    private fun timeOf(line: String) = textOf(line, "E").toLong().milliseconds

    private fun PriceMemory.read(
        line: String,
        now: Duration,
    ) = next(this, PriceEvent.Message(connection, readPriceMessage(line, SYMBOL)), now)

    // The expected price is cut out of the recorded text: "51020.36000000" is 5,102,036 cents.
    // The recording has no late or repeated trade, so they are made from its earlier lines.
    @Test
    fun `LT-6 the recording gives each price at its time and late trades change nothing`() {
        val begin = timeOf(recording.first())
        var memory = next(PriceMemory(), PriceEvent.Foreground, Duration.ZERO)
        memory = next(memory, PriceEvent.SocketOpen(memory.connection), Duration.ZERO)
        var newest: Price? = null
        var earlier: String? = null

        for (line in recording) {
            val now = timeOf(line) - begin
            assertEquals(newest, priceToTrade(memory, now), "before $line")
            memory = memory.read(line, now)
            if ("@aggTrade" in line) {
                val digits = textOf(line, "p").replace(".", "")
                newest = Price(digits.dropLast(6).toLong())
                assertEquals(PriceState.Live(newest), memory.state, line)
                assertEquals(memory, memory.read(line, now), "repeated $line")
                earlier?.let { assertEquals(memory, memory.read(it, now), "late $it") }
                earlier = line
            }
            assertEquals(newest, priceToTrade(memory, now), line)
        }
    }
}
