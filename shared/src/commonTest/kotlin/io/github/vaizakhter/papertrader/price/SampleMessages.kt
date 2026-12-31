package io.github.vaizakhter.papertrader.price

// Real messages, recorded on 31 December 2026 from
// wss://data-stream.binance.vision/stream?streams=btcusdt@aggTrade/btcusdt@kline_15m
// The tests change one field of them at a time.

internal const val SYMBOL = "btcusdt"

/** A trade. [price] and [id] are the raw JSON of the fields `p` and `a`. */
internal fun trade(
    price: String = "\"51020.36000000\"",
    id: String = "4188242299",
    symbol: String = SYMBOL,
): String =
    """{"stream":"$symbol@aggTrade","data":{"e":"aggTrade","E":1798727529932,""" +
        """"s":"${symbol.uppercase()}","a":$id,"p":$price,"q":"0.03811000",""" +
        """"f":7098380687,"l":7098380714,"T":1798727529932,"m":true,"M":true}}"""

/** A candle. [changes] replaces the raw JSON of fields of `k`, and null removes the field. */
internal fun candle(
    interval: String = "15m",
    symbol: String = SYMBOL,
    changes: Map<String, String?> = emptyMap(),
): String {
    val fields =
        mapOf(
            "t" to "1798727400000",
            "T" to "1798728299999",
            "s" to "\"${symbol.uppercase()}\"",
            "i" to "\"$interval\"",
            "f" to "7098355519",
            "L" to "7098380768",
            "o" to "\"50773.97000000\"",
            "c" to "\"51013.18000000\"",
            "h" to "\"51099.66000000\"",
            "l" to "\"50750.00000000\"",
            "v" to "\"136.71896000\"",
            "n" to "25250",
            "x" to "false",
            "q" to "\"6972054.92624050\"",
            "V" to "\"93.45002000\"",
            "Q" to "\"4765230.94765670\"",
            "B" to "\"0\"",
        )
    val k =
        (fields + changes)
            .filterValues { it != null }
            .entries
            .joinToString(",") { (name, value) -> "\"$name\":$value" }
    return """{"stream":"$symbol@kline_$interval","data":{"e":"kline","E":1798727530021,""" +
        """"s":"${symbol.uppercase()}","k":{$k}}}"""
}

internal const val SUCCESS_REPLY = """{"result":null,"id":1}"""

// The answer to a SUBSCRIBE with an id that is not allowed.
internal const val ERROR_REPLY =
    """{"error":{"code":2,"msg":"Invalid request: request ID must be an integer, """ +
        """a string matching '^[a-zA-Z0-9-_]{1,36}$', or null"}}"""

// Not recorded. From "WebSocket Streams for Binance" in Binance's official documentation.
internal const val SHUTDOWN =
    """{"stream":"!serverShutdown","data":{"e":"serverShutdown",""" +
        """"E":1770123456789,"T":1770124000000}}"""

/** 2.8, "Exact format": numbers that are not plain digits with an optional point and digits. */
internal val ODD_NUMBERS =
    listOf("+51075.05", "051075.05", "00.05", "51,075.05", "51075,05", "51_075.05", "51075.05f") +
        listOf(" 51075.05", "51075.05 ", " 51075.05 ", "51075.05\\n", "51075.", ".05") +
        listOf("\u0665\u0661\u0660\u0667\u0665.\u0660\u0665") // 51075.05 in Arabic digits

/** 2.8, "Exact format": raw JSON of numbers that are text, or not written as whole ones. */
internal val ODD_WHOLE_NUMBERS =
    listOf("\"123\"", "\"0\"", "\" 123\"", "123.0", "123.5", "1e3", "+123", "0123")
