package io.github.vaizakhter.papertrader.chart

import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Satoshis
import io.github.vaizakhter.papertrader.price.CandleUpdate
import java.io.File
import java.util.zip.GZIPInputStream
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** One period of real Binance history. `testdata/README.md` says where it comes from. */
internal class RecordedCandles(
    val name: String,
) {
    val minutes: List<CandleUpdate> = read("1m")
    private val seconds: Map<Instant, List<CandleUpdate>> =
        // The file of 2023 repeats some seconds after the market stopped.
        read("1s").distinctBy { it.start }.groupBy { minuteOf(it.start) }

    /** The candle of a minute after some of its seconds, as the live stream shows it. */
    fun partOf(
        minute: Instant,
        until: Instant,
    ): CandleUpdate? {
        val parts = seconds[minute].orEmpty().filter { it.start < until }
        if (parts.isEmpty()) return null
        return CandleUpdate(
            interval = "1m",
            start = minute,
            open = parts.first().open,
            high = parts.maxBy { it.high.cents }.high,
            low = parts.minBy { it.low.cents }.low,
            close = parts.last().close,
            volume = Satoshis(parts.sumOf { it.volume.value }),
            trades = parts.sumOf { it.trades },
            finished = false,
        )
    }

    private fun read(interval: String): List<CandleUpdate> {
        val file = File("../testdata/binance-candles-$interval-$name.csv.gz")
        return GZIPInputStream(file.inputStream()).bufferedReader().readLines().map { line ->
            val fields = line.split(",")
            CandleUpdate(
                interval = interval,
                start = Instant.fromEpochMilliseconds(fields[0].toLong()),
                open = priceOf(fields[1]),
                high = priceOf(fields[2]),
                low = priceOf(fields[3]),
                close = priceOf(fields[4]),
                volume = Satoshis(digitsOf(fields[5])),
                trades = fields[6].toLong(),
                finished = true,
            )
        }
    }

    // Binance always writes eight digits after the point.
    private fun digitsOf(text: String) = text.replace(".", "").toLong()

    private fun priceOf(text: String) = Price(digitsOf(text) / 1_000_000)
}

internal fun minuteOf(time: Instant): Instant {
    val length = 1.minutes.inWholeMilliseconds
    return Instant.fromEpochMilliseconds(time.toEpochMilliseconds() / length * length)
}

internal fun replyText(candles: List<CandleUpdate>): String =
    candles.joinToString(",", "[", "]") { candle ->
        val prices = listOf(candle.open, candle.high, candle.low, candle.close)
        val numbers = prices.joinToString(",") { "\"${it.cents / 100}.${twoDigits(it.cents)}\"" }
        val volume = "${candle.volume.value}".padStart(9, '0')
        "[${candle.start.toEpochMilliseconds()},$numbers," +
            "\"${volume.dropLast(
                8,
            )}.${volume.takeLast(8)}\",0,\"0\",${candle.trades},\"0\",\"0\",\"0\"]"
    }

private fun twoDigits(cents: Long) = "${cents % 100}".padStart(2, '0')
