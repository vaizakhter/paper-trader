package io.github.vaizakhter.papertrader.chart

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SmallCandlesTest {
    private val candles = parsedCandles(klinesText(20), "15m")

    @Test
    fun `F-84 20 candles fill 88 points`() {
        val small = checkNotNull(placeSmallCandles(candles, pixel = 0.5)).candles

        assertEquals(20, small.size)
        assertEquals(2.2, small.first().x, 1e-9)
        assertEquals(85.8, small.last().x, 1e-9)
    }

    @Test
    fun `F-84 they are scaled to their own highest and lowest price over 44 points`() {
        val small = checkNotNull(placeSmallCandles(candles, pixel = 0.5)).candles

        // The same 6% of the range is left free above and below as on the big chart (C-19).
        assertEquals(44 * 0.06 / 1.12, small.minOf { it.high }, 1e-9)
        assertEquals(44 - 44 * 0.06 / 1.12, small.maxOf { it.low }, 1e-9)
    }

    @Test
    fun `F-84 fewer than 20 candles fill the width and none give nothing`() {
        val small = checkNotNull(placeSmallCandles(candles.take(2), pixel = 0.5)).candles

        assertEquals(listOf(22.0, 66.0), small.map { it.x })
        assertNull(placeSmallCandles(emptyList(), pixel = 0.5))
    }
}
