package io.github.vaizakhter.papertrader.chart

import io.github.vaizakhter.papertrader.price.CandleUpdate
import kotlin.math.ln
import kotlin.math.pow
import kotlin.time.Duration
import kotlin.time.DurationUnit

private const val START_ZOOM = 50.0
private const val FEWEST_SHOWN = 20.0
private const val MOST_SHOWN = 150.0
private const val GLIDE_RATE = 0.998

// A view moved exactly to the edge of a candle can be off by the rounding of a Double.
private const val ROUNDING = 1e-6

data class ChartWindow(
    val first: Double,
    val zoom: Double,
)

fun newestWindow(
    total: Int,
    zoom: Double = START_ZOOM,
): ChartWindow = ChartWindow(maxOf(total - zoom, 0.0), zoom)

fun ChartWindow.shown(total: Int): Double = minOf(zoom, total.toDouble())

fun ChartWindow.showsNewest(total: Int): Boolean = total > 0 && shows(total - 1, total)

internal fun ChartWindow.shows(
    index: Int,
    total: Int,
): Boolean = index + 1 - first > ROUNDING && first + shown(total) - index > ROUNDING

fun ChartWindow.moved(
    by: Double,
    total: Int,
): ChartWindow = copy(first = (first + by).coerceIn(0.0, total - shown(total)))

fun ChartWindow.zoomed(
    by: Double,
    at: Double,
    total: Int,
): ChartWindow {
    val zoomed = copy(zoom = (shown(total) / by).coerceIn(FEWEST_SHOWN, MOST_SHOWN))
    return zoomed.moved(at * (shown(total) - zoomed.shown(total)), total)
}

fun ChartWindow.afterChange(
    before: List<CandleUpdate>,
    after: List<CandleUpdate>,
): ChartWindow {
    val hasNewCandle = before.lastOrNull()?.start != after.lastOrNull()?.start
    val follows = hasNewCandle && showsNewest(before.size)
    val sameCandles = if (follows) null else onSameCandles(before, after)
    return sameCandles ?: newestWindow(after.size, zoom)
}

internal fun ChartWindow.onSameCandles(
    before: List<CandleUpdate>,
    after: List<CandleUpdate>,
): ChartWindow? {
    val edge = before.getOrNull(first.toInt()) ?: return null
    val edgeNow = after.binarySearchBy(edge.start) { it.start }
    if (edgeNow < 0) return null
    return copy(first = edgeNow + first % 1).moved(0.0, after.size)
}

fun glideDistance(
    speed: Double,
    after: Duration,
): Double = speed * (GLIDE_RATE.pow(after.toDouble(DurationUnit.MILLISECONDS)) - 1) / ln(GLIDE_RATE)
