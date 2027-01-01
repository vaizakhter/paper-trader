package io.github.vaizakhter.papertrader.chart

import io.github.vaizakhter.papertrader.price.CandleUpdate
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

private val LENGTHS =
    mapOf(
        "1m" to 1.minutes,
        "15m" to 15.minutes,
        "1h" to 1.hours,
        "4h" to 4.hours,
        "1d" to 1.days,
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

private fun nextStart(candle: CandleUpdate): Instant? =
    LENGTHS[candle.interval]?.let { candle.start + it }
