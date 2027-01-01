package io.github.vaizakhter.papertrader.storage

import io.github.vaizakhter.papertrader.money.Cents
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Satoshis
import kotlin.time.Instant

internal data class Wallet(
    val usd: Cents,
    val btc: Satoshis,
    val lastPrice: LastPrice?,
)

internal data class LastPrice(
    val price: Price,
    val at: Instant,
)
