package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.chart.ChartSize
import io.github.vaizakhter.papertrader.chart.ChartState
import io.github.vaizakhter.papertrader.chart.InformationLine
import io.github.vaizakhter.papertrader.chart.LabelWidths
import io.github.vaizakhter.papertrader.chart.klinesText
import io.github.vaizakhter.papertrader.chart.newestView
import io.github.vaizakhter.papertrader.chart.parsedCandles
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Region
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration
import kotlin.time.Instant

private val REGION = Region('.', ',', 3, 3, clock24 = true, offsetAt = { Duration.ZERO })
private val UPDATED = Instant.parse("2026-12-31T14:32:00Z")

class BigChartTest {
    private val candles = parsedCandles(klinesText(60), "15m")
    private val size = ChartSize(width = 330.0, height = 400.0, pixel = 0.5)

    private fun chart(
        state: ChartState,
        live: Price? = null,
    ) = bigChart(state, candles, UPDATED, live, REGION)

    // Source: the "User sees" table of 3.2.
    @Test
    fun `3_2 loading has a placeholder and failed has its message`() {
        assertEquals(BigChart.Loading, chart(ChartState.Loading))
        assertEquals(BigChart.Failed, chart(ChartState.Failed))
    }

    @Test
    fun `3_2 every other state shows the candles`() {
        for (state in listOf(
            ChartState.Hidden,
            ChartState.Refreshing,
            ChartState.Ready,
            ChartState.Outdated,
        )) {
            assertEquals(candles, assertIs<BigChart.Shown>(chart(state)).candles)
        }
    }

    @Test
    fun `3_2 the placeholder stays until there are candles`() {
        for (state in listOf(ChartState.Hidden, ChartState.Refreshing, ChartState.Outdated)) {
            assertEquals(BigChart.Loading, bigChart(state, emptyList(), null, null, REGION))
        }
    }

    @Test
    fun `C-38 only refreshing and outdated say when the candles were updated`() {
        val lines =
            listOf(ChartState.Refreshing, ChartState.Outdated, ChartState.Ready).map {
                assertIs<BigChart.Shown>(chart(it)).information(newestView(candles), size)
            }

        assertEquals(
            listOf(
                InformationLine.Refreshing("14:32"),
                InformationLine.CouldNotRefresh("14:32"),
                null,
            ),
            lines,
        )
    }

    // The newest 50 candles start at 12:30, and the date at midnight would be cut off at the side.
    // Their closes run from $50,000.10 to $50,000.59, so $60,000 is above them.
    @Test
    fun `C-20 the line is at the live price and there is none without a price`() {
        val widths = LabelWidths(time = 40.0, date = 80.0)

        val above = assertIs<BigChart.Shown>(chart(ChartState.Ready, Price(6_000_000)))
        val none = assertIs<BigChart.Shown>(chart(ChartState.Ready))

        val view = newestView(candles)
        val drawing = assertNotNull(above.drawing(view, size, widths))
        assertEquals(0.0, drawing.places.livePrice)
        assertEquals(drawing.places.lines.size, drawing.prices.size)
        assertEquals(listOf("15:00", "18:00", "21:00"), drawing.times.map { it.text })
        assertNull(assertNotNull(none.drawing(view, size, widths)).places.livePrice)
    }

    @Test
    fun `C-22 nothing is drawn before the chart has a size`() {
        val shown = assertIs<BigChart.Shown>(chart(ChartState.Ready))

        val drawing =
            shown.drawing(newestView(candles), ChartSize(0.0, 0.0, 0.5), LabelWidths(0.0, 0.0))

        assertNull(drawing)
    }
}
