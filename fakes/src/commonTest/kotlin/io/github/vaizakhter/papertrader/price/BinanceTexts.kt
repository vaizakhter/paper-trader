package io.github.vaizakhter.papertrader.price

// 2.8: `p` is the price in dollars as text, and `a` is the trade ID.
internal fun trade(
    cents: Long,
    id: Long,
): String {
    val price = "${cents / 100}.${(cents % 100).toString().padStart(2, '0')}000000"
    return """{"stream":"btcusdt@aggTrade","data":{"e":"aggTrade","s":"BTCUSDT",""" +
        """"a":$id,"p":"$price"}}"""
}

internal const val CANDLE =
    """{"stream":"btcusdt@kline_15m","data":{"e":"kline","s":"BTCUSDT","k":{""" +
        """"t":1798727400000,"i":"15m","o":"50773.97","c":"51013.18","h":"51099.66",""" +
        """"l":"50750.00","v":"136.71896","n":25250,"x":false}}}"""
