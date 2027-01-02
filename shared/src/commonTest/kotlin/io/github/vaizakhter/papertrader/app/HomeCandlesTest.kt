package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.chart.ChartState
import io.github.vaizakhter.papertrader.chart.klinesText
import io.github.vaizakhter.papertrader.chart.parsedCandles
import kotlin.test.Test
import kotlin.test.assertEquals

class HomeCandlesTest {
    private val candles = parsedCandles(klinesText(60), "15m")

    @Test
    fun `F-84 loading is a gray shape and failed shows no candles`() {
        assertEquals(HomeCandles.Loading, homeCandles(ChartState.Loading, emptyList()))
        assertEquals(HomeCandles.Nothing, homeCandles(ChartState.Failed, emptyList()))
    }

    @Test
    fun `F-84 every other state shows the newest 20 candles`() {
        for (state in listOf(ChartState.Refreshing, ChartState.Ready, ChartState.Outdated)) {
            assertEquals(HomeCandles.Shown(candles.takeLast(20)), homeCandles(state, candles))
        }
    }

    @Test
    fun `F-84 candles stay while the chart is hidden and nothing is loaded at the start`() {
        assertEquals(
            HomeCandles.Shown(candles.takeLast(20)),
            homeCandles(ChartState.Hidden, candles),
        )
        assertEquals(HomeCandles.Loading, homeCandles(ChartState.Hidden, emptyList()))
    }
}
