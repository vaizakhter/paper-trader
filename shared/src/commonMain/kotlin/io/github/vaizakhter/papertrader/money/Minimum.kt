package io.github.vaizakhter.papertrader.money

private val MINIMUM_ORDER = Cents(500)

// Without the exemption, a balance worth less than $5.00 could never be sold (F-11).
fun meetsMinimum(
    side: Side,
    usd: Cents,
    wholeBalance: Boolean,
): Boolean = usd.value >= MINIMUM_ORDER.value || (side == Side.Sell && wholeBalance)
