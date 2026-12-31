package io.github.vaizakhter.papertrader.money

private val MINIMUM_ORDER = Cents(500)

/** F-11. Selling the whole balance is exempt, so that a small balance can always be sold. */
fun meetsMinimum(
    side: Side,
    usd: Cents,
    wholeBalance: Boolean,
): Boolean = usd.value >= MINIMUM_ORDER.value || (side == Side.Sell && wholeBalance)
