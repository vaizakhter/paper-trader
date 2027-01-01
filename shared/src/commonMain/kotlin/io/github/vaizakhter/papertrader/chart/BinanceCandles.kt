package io.github.vaizakhter.papertrader.chart

import io.github.vaizakhter.papertrader.money.Satoshis
import io.github.vaizakhter.papertrader.price.CandleUpdate
import io.github.vaizakhter.papertrader.price.SATOSHI_DECIMALS
import io.github.vaizakhter.papertrader.price.readGoodPrice
import io.github.vaizakhter.papertrader.price.readJson
import io.github.vaizakhter.papertrader.price.readSmallestUnits
import io.github.vaizakhter.papertrader.price.readWholeNumber
import kotlinx.serialization.json.JsonArray
import kotlin.time.Instant

private const val MAIN_REST_HOST = "https://data-api.binance.vision"
private const val BACKUP_REST_HOST = "https://api.binance.com"
internal const val CANDLE_LIMIT = 300
private const val CANDLE_FIELDS = 9

internal fun klinesAddress(
    symbol: String,
    interval: String,
    onBackup: Boolean = false,
    before: Instant? = null,
): String {
    val host = if (onBackup) BACKUP_REST_HOST else MAIN_REST_HOST
    val end = before?.let { "&endTime=${it.toEpochMilliseconds() - 1}" }.orEmpty()
    return "$host/api/v3/klines?symbol=${symbol.uppercase()}&interval=$interval" +
        "&limit=$CANDLE_LIMIT$end"
}

/** An empty page is good: there is nothing older. Null is a bad page. */
internal fun readOlderPage(
    text: String,
    interval: String,
    before: Instant,
): List<CandleUpdate>? {
    if ((readJson(text) as? JsonArray)?.isEmpty() == true) return emptyList()
    val page = readKlines(text, interval)?.takeIf { it.last().start < before }
    return page?.map { it.copy(finished = true) }
}

internal fun readKlines(
    text: String,
    interval: String,
): List<CandleUpdate>? {
    val rows = readJson(text) as? JsonArray ?: return null
    if (rows.isEmpty()) return null
    val candles = ArrayList<CandleUpdate>(rows.size)
    var lastStart: Long? = null
    for ((index, row) in rows.withIndex()) {
        val fields = row as? JsonArray ?: return null
        if (fields.size < CANDLE_FIELDS) return null
        val start = readWholeNumber(fields[0])?.takeIf { it >= 0 } ?: return null
        if (lastStart != null && start <= lastStart) return null
        val high = readGoodPrice(fields[2]) ?: return null
        val low = readGoodPrice(fields[3]) ?: return null
        if (high.cents < low.cents) return null
        val volume =
            readSmallestUnits(fields[5], SATOSHI_DECIMALS)?.let(::Satoshis) ?: return null
        val trades = readWholeNumber(fields[8])?.takeIf { it >= 0 } ?: return null
        candles +=
            CandleUpdate(
                interval = interval,
                start = Instant.fromEpochMilliseconds(start),
                open = readGoodPrice(fields[1]) ?: return null,
                high = high,
                low = low,
                close = readGoodPrice(fields[4]) ?: return null,
                volume = volume,
                trades = trades,
                finished = index < rows.lastIndex,
            )
        lastStart = start
    }
    return candles
}
