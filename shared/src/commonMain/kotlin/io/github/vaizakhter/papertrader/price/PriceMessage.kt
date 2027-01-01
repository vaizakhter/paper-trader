package io.github.vaizakhter.papertrader.price

import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Satoshis
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

internal sealed interface PriceMessage {
    data class GoodPrice(
        val price: Price,
        val tradeId: Long,
    ) : PriceMessage

    data object BadPrice : PriceMessage

    data class Candle(
        val update: CandleUpdate,
    ) : PriceMessage

    data object BrokenCandle : PriceMessage

    data object Lost : PriceMessage

    data object Reply : PriceMessage
}

data class CandleUpdate(
    val interval: String,
    val start: Instant,
    val open: Price,
    val high: Price,
    val low: Price,
    val close: Price,
    val volume: Satoshis,
    val trades: Long,
    val finished: Boolean,
)

private const val HIGHEST_GOOD_CENTS = 1_000_000_00L
private const val CENT_DECIMALS = 2
internal const val SATOSHI_DECIMALS = 8
private const val MAIN_STREAM_HOST = "wss://data-stream.binance.vision"
private const val BACKUP_STREAM_HOST = "wss://stream.binance.com:9443"
private const val TOO_MANY_REQUESTS = 429
private const val BANNED = 418
private val WAIT_IF_BINANCE_DOES_NOT_SAY = 60.seconds
private val SHORTEST_ASKED_WAIT = 1.seconds
internal const val BTC_USD = "btcusdt"
internal const val START_INTERVAL = "15m"

internal fun streamAddress(
    symbol: String,
    interval: String = START_INTERVAL,
    onBackup: Boolean = false,
): String {
    val host = if (onBackup) BACKUP_STREAM_HOST else MAIN_STREAM_HOST
    return "$host/stream?streams=$symbol@aggTrade/${candleStream(symbol, interval)}"
}

internal fun changeIntervalMessages(
    symbol: String,
    old: String,
    new: String,
    firstId: Int,
): List<String> =
    listOf(
        request("UNSUBSCRIBE", candleStream(symbol, old), firstId),
        request("SUBSCRIBE", candleStream(symbol, new), firstId + 1),
    )

internal fun askedToWait(refused: SocketEvent.Refused): Duration? =
    askedToWait(refused.status, refused.retryAfter)

internal fun askedToWait(
    status: Int,
    retryAfter: Duration?,
): Duration? =
    when (status) {
        TOO_MANY_REQUESTS, BANNED -> {
            retryAfter?.takeIf { it >= SHORTEST_ASKED_WAIT } ?: WAIT_IF_BINANCE_DOES_NOT_SAY
        }

        else -> {
            null
        }
    }

internal fun readPriceMessage(
    text: String,
    symbol: String,
): PriceMessage {
    val message = readJson(text) as? JsonObject ?: return PriceMessage.BadPrice
    if ("stream" !in message) return readReply(message)

    val stream = readText(message["stream"]) ?: return PriceMessage.BadPrice
    val data = message["data"] as? JsonObject
    val anyCandleStream = candleStream(symbol, interval = "")
    return when {
        stream == "$symbol@aggTrade" -> readTrade(data)
        stream.startsWith(anyCandleStream) -> readCandle(data, stream.removePrefix(anyCandleStream))
        stream == "!serverShutdown" -> PriceMessage.Lost
        else -> PriceMessage.BadPrice
    }
}

internal fun isNewer(
    tradeId: Long,
    last: Long?,
): Boolean = last == null || tradeId > last

private fun candleStream(
    symbol: String,
    interval: String,
): String = "$symbol@kline_$interval"

private fun request(
    method: String,
    stream: String,
    id: Int,
): String = """{"method":"$method","params":["$stream"],"id":$id}"""

internal fun readJson(text: String): JsonElement? =
    try {
        Json.parseToJsonElement(text)
    } catch (_: SerializationException) {
        null
    }

private fun readReply(message: JsonObject): PriceMessage =
    when {
        // Binance sends errors inside "error", but its documentation shows them without it (2.8).
        "error" in message || "code" in message -> PriceMessage.Lost

        message["result"] == JsonNull && "id" in message -> PriceMessage.Reply

        else -> PriceMessage.BadPrice
    }

private fun readTrade(data: JsonObject?): PriceMessage {
    val price = readGoodPrice(data?.get("p")) ?: return PriceMessage.BadPrice
    val tradeId = readWholeNumber(data?.get("a")) ?: return PriceMessage.BadPrice
    return PriceMessage.GoodPrice(price, tradeId)
}

private fun readCandle(
    data: JsonObject?,
    interval: String,
): PriceMessage =
    readCandleUpdate(data, interval)?.let { PriceMessage.Candle(it) } ?: PriceMessage.BrokenCandle

private fun readCandleUpdate(
    data: JsonObject?,
    interval: String,
): CandleUpdate? {
    val candle = data?.get("k") as? JsonObject ?: return null
    if (readText(candle["i"]) != interval) return null
    val start = readWholeNumber(candle["t"]) ?: return null
    val high = readGoodPrice(candle["h"]) ?: return null
    val low = readGoodPrice(candle["l"]) ?: return null
    if (high.cents < low.cents) return null
    return CandleUpdate(
        interval = interval,
        start = Instant.fromEpochMilliseconds(start),
        open = readGoodPrice(candle["o"]) ?: return null,
        high = high,
        low = low,
        close = readGoodPrice(candle["c"]) ?: return null,
        volume = Satoshis(readSmallestUnits(candle["v"], SATOSHI_DECIMALS) ?: return null),
        trades = readWholeNumber(candle["n"]) ?: return null,
        finished = readTrueOrFalse(candle["x"]) ?: return null,
    )
}

internal fun readGoodPrice(value: JsonElement?): Price? =
    readSmallestUnits(value, CENT_DECIMALS)
        ?.takeIf { it in 1..HIGHEST_GOOD_CENTS }
        ?.let { Price(it) }

internal fun readSmallestUnits(
    value: JsonElement?,
    decimals: Int,
): Long? {
    val text = readText(value) ?: return null
    val whole = text.substringBefore('.')
    val fraction = text.substringAfter('.', missingDelimiterValue = "0")
    if (!isWholeNumber(whole) || !isDigits(fraction)) return null
    if (fraction.drop(decimals).any { it != '0' }) return null
    return (whole + fraction.take(decimals).padEnd(decimals, '0')).toLongOrNull()
}

// The library's own readers also accept numbers in quotes, 1e3 and TRUE, which 2.8 forbids.
internal fun readWholeNumber(value: JsonElement?): Long? =
    readUnquoted(value)?.takeIf { isWholeNumber(it) }?.toLongOrNull()

private fun readTrueOrFalse(value: JsonElement?): Boolean? =
    when (readUnquoted(value)) {
        "true" -> true
        "false" -> false
        else -> null
    }

private fun readText(value: JsonElement?): String? =
    (value as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun readUnquoted(value: JsonElement?): String? =
    (value as? JsonPrimitive)?.takeIf { !it.isString }?.content

private fun isWholeNumber(text: String): Boolean =
    isDigits(text) && (text == "0" || !text.startsWith('0'))

// `isDigit()` also accepts the digits of other alphabets, which 2.8 forbids.
private fun isDigits(text: String): Boolean = text.isNotEmpty() && text.all { it in '0'..'9' }
