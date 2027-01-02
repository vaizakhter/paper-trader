package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.chart.ChartState
import io.github.vaizakhter.papertrader.chart.SMALL_CANDLES
import io.github.vaizakhter.papertrader.price.CandleUpdate

sealed interface HomeCandles {
    data object Loading : HomeCandles

    data object Nothing : HomeCandles

    data class Shown(
        val newest: List<CandleUpdate>,
    ) : HomeCandles
}

internal fun homeCandles(
    state: ChartState,
    candles: List<CandleUpdate>,
): HomeCandles =
    when (state) {
        ChartState.Loading -> {
            HomeCandles.Loading
        }

        ChartState.Failed -> {
            HomeCandles.Nothing
        }

        ChartState.Hidden,
        ChartState.Refreshing,
        ChartState.Ready,
        ChartState.Outdated,
        -> {
            if (candles.isEmpty()) {
                HomeCandles.Loading
            } else {
                HomeCandles.Shown(candles.takeLast(SMALL_CANDLES))
            }
        }
    }
