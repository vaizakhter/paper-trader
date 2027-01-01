package io.github.vaizakhter.papertrader.money

sealed interface Amount {
    data class Usd(
        val cents: Cents,
    ) : Amount

    data class Btc(
        val satoshis: Satoshis,
    ) : Amount
}
