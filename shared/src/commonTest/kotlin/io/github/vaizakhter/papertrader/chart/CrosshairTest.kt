package io.github.vaizakhter.papertrader.chart

import io.github.vaizakhter.papertrader.money.germany
import io.github.vaizakhter.papertrader.money.unitedStates
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CrosshairTest {
    private val size = ChartSize(width = 100.0, height = 400.0, pixel = 0.5)

    private fun viewAt(x: Double): ChartView {
        val candles =
            (0..99).map {
                candleAt(
                    it,
                    open = 50_000_99L + it * 100,
                    high = 60_000_00,
                    low = 1_234_56,
                    close = 51_075_05,
                )
            }
        return newestView(candles).copy(touch = ChartTouch.Crosshair(candles.last().start, x))
    }

    private fun openAt(x: Double): String? = viewAt(x).crosshairTexts(size, unitedStates)?.open

    @Test
    fun `C-27 C-38 the candle under the finger shows its time and prices in whole dollars`() {
        // Hour 75 after 31 Dec 2026 00:00 UTC is 3 Jan 03:00 UTC.
        assertEquals(
            CrosshairTexts("2 Jan 2027, 10:00 PM", "$50,075", "$60,000", "$1,234", "$51,075"),
            viewAt(50.0).crosshairTexts(size, unitedStates),
        )
        assertEquals(
            CrosshairTexts("3 Jan 2027, 04:00", "$50.075", "$60.000", "$1.234", "$51.075"),
            viewAt(50.0).crosshairTexts(size, germany),
        )
    }

    @Test
    fun `C-27 the finger picks a candle from its left side to its right side`() {
        assertEquals("$50,074", openAt(49.9))
        assertEquals("$50,075", openAt(50.0))
        assertEquals("$50,075", openAt(51.9))
        assertEquals("$50,076", openAt(52.0))
    }

    @Test
    fun `C-27 the finger picks the right candle when the first one is half off screen`() {
        val view = viewAt(50.0).let { it.copy(window = it.window.copy(first = 49.5)) }

        assertEquals("$50,074", view.crosshairTexts(size, unitedStates)?.open)
        val right = view.copy(touch = ChartTouch.Crosshair(view.candles.last().start, 51.0))
        assertEquals("$50,075", right.crosshairTexts(size, unitedStates)?.open)
    }

    @Test
    fun `C-27 a finger beside the chart picks the first or last candle on screen`() {
        assertEquals("$50,050", openAt(-30.0))
        assertEquals("$50,099", openAt(100.0))
        assertEquals("$50,099", openAt(500.0))
    }

    @Test
    fun `C-38 only 1h and 4h show the date before the time`() {
        fun timeOn(interval: String): String? {
            val view = viewAt(50.0)
            val candles = view.candles.map { it.copy(interval = interval) }
            return view.copy(candles = candles).crosshairTexts(size, germany)?.time
        }

        assertEquals("04:00", timeOn("15m"))
        assertEquals("3 Jan 2027, 04:00", timeOn("1h"))
        assertEquals("3 Jan 2027, 04:00", timeOn("4h"))
    }

    @Test
    fun `C-22 C-38 a candle of a day shows its UTC date`() {
        val view = viewAt(0.0)
        val days = view.copy(candles = view.candles.map { it.copy(interval = "1d") })

        // Hour 50 is 2 Jan 02:00 UTC, which is still 1 Jan in New York.
        assertEquals("2 Jan 2027", days.crosshairTexts(size, unitedStates)?.time)
    }

    @Test
    fun `C-27 without a finger or candles there is no crosshair`() {
        assertNull(viewAt(0.0).copy(touch = ChartTouch.Idle).crosshairTexts(size, unitedStates))
        assertNull(viewAt(0.0).copy(candles = emptyList()).crosshairTexts(size, unitedStates))
    }
}
