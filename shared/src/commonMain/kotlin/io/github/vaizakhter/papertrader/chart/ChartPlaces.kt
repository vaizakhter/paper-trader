package io.github.vaizakhter.papertrader.chart

import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.price.CandleUpdate
import kotlin.math.ceil
import kotlin.math.floor

private const val CANDLES_SHARE = 0.75
private const val VOLUME_SHARE = 0.15
private const val BODY_SHARE = 0.7
private const val SPACE_SHARE = 0.06
private const val FLAT_RANGE_SHARE = 0.001
private const val MOST_LINES = 5
private const val CANDLES_BESIDE = 2
private const val SMALL_WIDTH = 88.0
private const val SMALL_HEIGHT = 44.0
internal const val SMALL_CANDLES = 20

data class ChartSize(
    val width: Double,
    val height: Double,
    val pixel: Double,
)

data class CandlePlace(
    val x: Double,
    val width: Double,
    val high: Double,
    val bodyTop: Double,
    val bodyBottom: Double,
    val low: Double,
    val volumeTop: Double,
    val rises: Boolean,
)

data class PriceLine(
    val price: Price,
    val y: Double,
)

data class ChartPlaces(
    val candles: List<CandlePlace>,
    val lines: List<PriceLine>,
    val livePrice: Double?,
    val candlesBottom: Double,
    val volumeBottom: Double,
)

fun placeChart(
    candles: List<CandleUpdate>,
    window: ChartWindow,
    size: ChartSize,
    live: Price?,
): ChartPlaces? {
    if (candles.isEmpty()) return null
    val shown = window.shown(candles.size)
    val first = window.moved(0.0, candles.size).first
    val onScreen = floor(first).toInt()..<ceil(first + shown).toInt()
    val visible = candles.slice(onScreen)
    val scale = PriceScale(visible, size.height * CANDLES_SHARE)
    val volumeHeight = size.height * VOLUME_SHARE
    val volumeBottom = scale.height + volumeHeight
    val mostVolume = visible.maxOf { it.volume.value }.coerceAtLeast(1)
    val slot = size.width / shown
    val drawn =
        maxOf(
            onScreen.first - CANDLES_BESIDE,
            0,
        )..minOf(onScreen.last + CANDLES_BESIDE, candles.lastIndex)
    return ChartPlaces(
        candles =
            drawn.map { index ->
                val candle = candles[index]
                val open = scale.y(candle.open.cents)
                val close = scale.y(candle.close.cents)
                val middle = (open + close) / 2
                val halfBody = maxOf(maxOf(open, close) - middle, size.pixel / 2)
                CandlePlace(
                    x = (index + 0.5 - first) * slot,
                    width = maxOf(slot * BODY_SHARE, size.pixel),
                    high = scale.y(candle.high.cents),
                    bodyTop = middle - halfBody,
                    bodyBottom = middle + halfBody,
                    low = scale.y(candle.low.cents),
                    volumeTop = volumeBottom - volumeHeight * candle.volume.value / mostVolume,
                    rises = candle.close.cents >= candle.open.cents,
                )
            },
        lines = scale.roundPrices().map { PriceLine(Price(it), scale.y(it)) },
        livePrice = live?.let { scale.y(it.cents).coerceIn(0.0, scale.height) },
        candlesBottom = scale.height,
        volumeBottom = volumeBottom,
    )
}

fun placeSmallCandles(
    newest: List<CandleUpdate>,
    pixel: Double,
): ChartPlaces? =
    placeChart(
        candles = newest,
        window = ChartWindow(first = 0.0, zoom = SMALL_CANDLES.toDouble()),
        size = ChartSize(SMALL_WIDTH, SMALL_HEIGHT / CANDLES_SHARE, pixel),
        live = null,
    )

private class PriceScale(
    visible: List<CandleUpdate>,
    val height: Double,
) {
    private val top: Double
    private val bottom: Double

    init {
        val low = visible.minOf { it.low.cents }
        val high = visible.maxOf { it.high.cents }
        val range = if (high > low) (high - low).toDouble() else high * FLAT_RANGE_SHARE
        val middle = (high + low) / 2.0
        val half = range * (0.5 + SPACE_SHARE)
        top = middle + half
        bottom = middle - half
    }

    fun y(cents: Long): Double = (top - cents) / (top - bottom) * height

    fun roundPrices(): List<Long> {
        val step = roundSteps().first { lastLine(it) - firstLine(it) < MOST_LINES }
        return (firstLine(step)..lastLine(step)).map { it * step }
    }

    private fun firstLine(step: Long): Long = ceil(bottom / step).toLong()

    private fun lastLine(step: Long): Long = floor(top / step).toLong()

    private fun roundSteps(): Sequence<Long> =
        generateSequence(1L) { it * 10 }.flatMap { sequenceOf(it, it * 2, it * 5) }
}
