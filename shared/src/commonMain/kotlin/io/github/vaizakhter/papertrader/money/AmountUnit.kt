package io.github.vaizakhter.papertrader.money

enum class AmountUnit(
    internal val decimals: Int,
) {
    Usd(decimals = 2),
    Btc(decimals = 8),
}
