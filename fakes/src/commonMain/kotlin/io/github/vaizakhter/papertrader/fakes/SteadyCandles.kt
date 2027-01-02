package io.github.vaizakhter.papertrader.fakes

import io.github.vaizakhter.papertrader.app.BigChart
import io.github.vaizakhter.papertrader.chart.CandleReply
import io.github.vaizakhter.papertrader.chart.CandleSource
import io.github.vaizakhter.papertrader.chart.ChartState
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Region
import io.github.vaizakhter.papertrader.money.Satoshis
import io.github.vaizakhter.papertrader.price.CandleUpdate
import kotlin.math.abs
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

// $51,075.05, the same as the steady price.
private const val NEWEST_CLOSE = 5_107_505L
private const val WICK = 1_500L
private const val CANDLES = 300
private const val EXAMPLE_INTERVAL = "15m"
private const val VOLUME_PER_CENT = 20_000L
private val LENGTHS =
    mapOf("1m" to 1.minutes, EXAMPLE_INTERVAL to 15.minutes, "1h" to 1.hours, "4h" to 4.hours) +
        ("1d" to 1.days)

// The sum is 0, so the prices never run away.
private val STEPS = listOf(4_000L, 2_500L, -3_000L, 6_000L, -2_000L, -5_500L, 1_500L, -3_500L)

class SteadyCandles(
    private val clock: Clock,
) : CandleSource {
    override suspend fun get(address: String): CandleReply {
        val isOlderPage = "endTime" in address
        val interval = address.substringAfter("interval=").substringBefore('&')
        val candles = if (isOlderPage) emptyList() else candlesUntil(clock.now(), CANDLES, interval)
        return CandleReply.Ok(candles.joinToString(prefix = "[", postfix = "]", transform = ::row))
    }
}

// The specs use the US separators with a 24-hour clock.
private val EXAMPLE_REGION = Region('.', ',', 3, 3, clock24 = true, offsetAt = { Duration.ZERO })
private val EXAMPLE_TIME = Instant.parse("2026-12-31T14:32:00Z")

fun exampleCandles(count: Int): List<CandleUpdate> =
    candlesUntil(EXAMPLE_TIME, count, EXAMPLE_INTERVAL)

fun exampleChart(state: ChartState): BigChart.Shown =
    BigChart.Shown(
        candles = exampleCandles(CANDLES),
        state = state,
        updatedAt = EXAMPLE_TIME,
        live = Price(NEWEST_CLOSE),
        region = EXAMPLE_REGION,
    )

private fun candlesUntil(
    now: Instant,
    count: Int,
    interval: String,
): List<CandleUpdate> {
    val length = LENGTHS.getValue(interval).inWholeMilliseconds
    val newest = now.toEpochMilliseconds().floorDiv(length)
    var close = NEWEST_CLOSE
    return List(count) { back ->
        val step = STEPS[back % STEPS.size]
        val open = close - step
        CandleUpdate(
            interval = interval,
            start = Instant.fromEpochMilliseconds((newest - back) * length),
            open = Price(open),
            high = Price(maxOf(open, close) + WICK),
            low = Price(minOf(open, close) - WICK),
            close = Price(close),
            volume = Satoshis(abs(step) * VOLUME_PER_CENT),
            trades = 1,
            finished = back > 0,
        ).also { close = open }
    }.reversed()
}

private fun row(candle: CandleUpdate): String {
    val start = candle.start.toEpochMilliseconds()
    val end = start + LENGTHS.getValue(candle.interval).inWholeMilliseconds - 1
    val prices =
        listOf(candle.open, candle.high, candle.low, candle.close).joinToString {
            "\"${it.cents / 100}.${(it.cents % 100).toString().padStart(2, '0')}\""
        }
    return """[$start,$prices,"0.${"${candle.volume.value}".padStart(
        8,
        '0',
    )}",$end,"1.0",${candle.trades},"0","0","0"]"""
}
