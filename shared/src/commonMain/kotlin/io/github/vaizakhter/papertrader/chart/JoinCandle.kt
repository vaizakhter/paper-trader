package io.github.vaizakhter.papertrader.chart

import io.github.vaizakhter.papertrader.price.CandleUpdate
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

internal const val DAY_INTERVAL = "1d"

internal val LENGTHS =
    mapOf(
        "1m" to 1.minutes,
        "15m" to 15.minutes,
        "1h" to 1.hours,
        "4h" to 4.hours,
        DAY_INTERVAL to 1.days,
    )

/** Null when candles are missing, so that they have to be fetched again. */
internal fun joinCandle(
    candles: List<CandleUpdate>,
    update: CandleUpdate,
): List<CandleUpdate>? {
    val last = candles.last()
    return when {
        update.start < last.start -> candles
        update.start == last.start && update.trades < last.trades -> candles
        update.start == last.start -> candles.dropLast(1) + update
        last.finished && update.start == nextStart(last) -> candles + update
        else -> null
    }
}

/** Puts a fetched set in place of the newest candles, and keeps the older ones if they fit (C-42). */
internal fun joinFetched(
    shown: List<CandleUpdate>,
    fetched: List<CandleUpdate>,
): List<CandleUpdate> {
    val newest =
        shown
            .filter { isNewer(it, than = fetched.last()) }
            // A reply can be older than the live candles that were added before it (C-11).
            .fold(fetched) { joined, candle -> joinCandle(joined, candle) ?: return shown }
    val start = fetched.first().start
    val older = shown.filter { it.start < start }
    val last = older.lastOrNull() ?: return newest
    val fits = shown.last().start >= start || nextStart(last) == start
    return if (last.finished && fits) older + newest else newest
}

private fun isNewer(
    candle: CandleUpdate,
    than: CandleUpdate,
): Boolean {
    val hasMore = candle.finished || candle.trades > than.trades
    return candle.start > than.start || (candle.start == than.start && hasMore)
}

private fun nextStart(candle: CandleUpdate): Instant? =
    LENGTHS[candle.interval]?.let { candle.start + it }
