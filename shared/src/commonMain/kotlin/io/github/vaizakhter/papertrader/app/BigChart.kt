package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.chart.ChartPlaces
import io.github.vaizakhter.papertrader.chart.ChartSize
import io.github.vaizakhter.papertrader.chart.ChartState
import io.github.vaizakhter.papertrader.chart.ChartView
import io.github.vaizakhter.papertrader.chart.InformationLine
import io.github.vaizakhter.papertrader.chart.LabelSamples
import io.github.vaizakhter.papertrader.chart.LabelWidths
import io.github.vaizakhter.papertrader.chart.TimeLabel
import io.github.vaizakhter.papertrader.chart.informationLine
import io.github.vaizakhter.papertrader.chart.labelSamples
import io.github.vaizakhter.papertrader.chart.placeChart
import io.github.vaizakhter.papertrader.chart.priceTexts
import io.github.vaizakhter.papertrader.chart.timeLabels
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Region
import io.github.vaizakhter.papertrader.price.CandleUpdate
import kotlin.time.Instant

sealed interface BigChart {
    data object Loading : BigChart

    data object Failed : BigChart

    data class Shown(
        val candles: List<CandleUpdate>,
        val state: ChartState,
        val updatedAt: Instant?,
        val live: Price?,
        val region: Region,
    ) : BigChart {
        val labelSamples: LabelSamples get() = labelSamples(region)

        fun drawing(
            view: ChartView,
            size: ChartSize,
            widths: LabelWidths,
        ): ChartDrawing? {
            if (size.width <= 0 || size.height <= 0) return null
            val places = placeChart(view.candles, view.window, size, live) ?: return null
            return ChartDrawing(
                places = places,
                prices = places.priceTexts(region),
                times = view.timeLabels(size, widths, region),
            )
        }

        fun information(
            view: ChartView,
            size: ChartSize,
        ): InformationLine? = view.informationLine(state, updatedAt, size, region)
    }
}

data class ChartDrawing(
    val places: ChartPlaces,
    val prices: List<String>,
    val times: List<TimeLabel>,
)

internal fun bigChart(
    state: ChartState,
    candles: List<CandleUpdate>,
    updatedAt: Instant?,
    live: Price?,
    region: Region,
): BigChart =
    when (state) {
        ChartState.Loading -> {
            BigChart.Loading
        }

        ChartState.Failed -> {
            BigChart.Failed
        }

        ChartState.Hidden,
        ChartState.Refreshing,
        ChartState.Ready,
        ChartState.Outdated,
        -> {
            if (candles.isEmpty()) {
                BigChart.Loading
            } else {
                BigChart.Shown(candles, state, updatedAt, live, region)
            }
        }
    }
