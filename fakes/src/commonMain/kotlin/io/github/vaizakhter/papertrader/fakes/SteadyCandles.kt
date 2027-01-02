package io.github.vaizakhter.papertrader.fakes

import io.github.vaizakhter.papertrader.chart.CandleReply
import io.github.vaizakhter.papertrader.chart.CandleSource
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Satoshis
import io.github.vaizakhter.papertrader.price.CandleUpdate
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

// $51,075.05, the same as the steady price.
private const val NEWEST_CLOSE = 5_107_505L
private const val WICK = 1_500L
private const val CANDLES = 300
private val LENGTH = 15.minutes

// The sum is 0, so the prices never run away.
private val STEPS = listOf(4_000L, 2_500L, -3_000L, 6_000L, -2_000L, -5_500L, 1_500L, -3_500L)

class SteadyCandles(
    private val clock: Clock,
) : CandleSource {
    override suspend fun get(address: String): CandleReply {
        val isOlderPage = "endTime" in address
        val candles = if (isOlderPage) emptyList() else candlesUntil(clock.now(), CANDLES)
        return CandleReply.Ok(candles.joinToString(prefix = "[", postfix = "]", transform = ::row))
    }
}

private val EXAMPLE_TIME = Instant.parse("2026-12-31T14:32:00Z")

fun exampleCandles(count: Int): List<CandleUpdate> = candlesUntil(EXAMPLE_TIME, count)

private fun candlesUntil(
    now: Instant,
    count: Int,
): List<CandleUpdate> {
    val newest = now.toEpochMilliseconds().floorDiv(LENGTH.inWholeMilliseconds)
    var close = NEWEST_CLOSE
    return List(count) { back ->
        val step = STEPS[back % STEPS.size]
        val open = close - step
        CandleUpdate(
            interval = "15m",
            start = Instant.fromEpochMilliseconds((newest - back) * LENGTH.inWholeMilliseconds),
            open = Price(open),
            high = Price(maxOf(open, close) + WICK),
            low = Price(minOf(open, close) - WICK),
            close = Price(close),
            volume = Satoshis(100_000_000),
            trades = 1,
            finished = back > 0,
        ).also { close = open }
    }.reversed()
}

private fun row(candle: CandleUpdate): String {
    val start = candle.start.toEpochMilliseconds()
    val end = start + LENGTH.inWholeMilliseconds - 1
    val prices =
        listOf(candle.open, candle.high, candle.low, candle.close).joinToString {
            "\"${it.cents / 100}.${(it.cents % 100).toString().padStart(2, '0')}\""
        }
    return """[$start,$prices,"1.00000000",$end,"1.0",${candle.trades},"0","0","0"]"""
}
