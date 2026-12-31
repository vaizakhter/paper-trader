package io.github.vaizakhter.papertrader.money

/** What the user asked for. It is always exact, and only the other side is rounded (M-4). */
sealed interface Amount {
    data class Usd(
        val cents: Cents,
    ) : Amount

    data class Btc(
        val satoshis: Satoshis,
    ) : Amount
}
