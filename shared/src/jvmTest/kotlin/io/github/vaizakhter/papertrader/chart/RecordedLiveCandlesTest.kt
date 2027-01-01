package io.github.vaizakhter.papertrader.chart

import io.github.vaizakhter.papertrader.price.CandleUpdate
import io.github.vaizakhter.papertrader.price.PriceMessage
import io.github.vaizakhter.papertrader.price.SYMBOL
import io.github.vaizakhter.papertrader.price.readPriceMessage
import java.io.File
import java.util.zip.GZIPInputStream
import kotlin.test.Test
import kotlin.test.assertEquals

/** CT-2: real candle messages. `testdata/README.md` says how they were recorded. */
class RecordedLiveCandlesTest {
    @Test
    fun `CT-2 30 minutes of real messages give every candle with one fetch`() =
        chartTest {
            val updates = recordedUpdates()
            val final = updates.filter { it.finished }
            assertEquals(30, final.size)
            source.onGet = { _, _ -> CandleReply.Ok(replyText(updates.take(1))) }
            chart.changeInterval("1m")
            chart.show()
            runCurrent()
            price.connect()

            updates.forEach { price.send(it) }

            assertEquals(final, chart.candles.value.filter { it.finished })
            assertEquals(updates.last(), chart.candles.value.last())
            assertEquals(1, source.addresses.size)
        }

    private fun recordedUpdates(): List<CandleUpdate> =
        GZIPInputStream(File("../testdata/binance-messages-2026-12-31.txt.gz").inputStream())
            .bufferedReader()
            .useLines { lines ->
                lines
                    .filter { "@kline_1m" in it }
                    .map { (readPriceMessage(it, SYMBOL) as PriceMessage.Candle).update }
                    .toList()
            }
}
