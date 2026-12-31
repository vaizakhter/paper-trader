package io.github.vaizakhter.papertrader.money

private const val SATOSHIS_IN_1_BTC = 100_000_000L

/** Both sides of a trade, or why there is no trade. */
sealed interface Quote {
    data class Ok(
        val usd: Cents,
        val btc: Satoshis,
    ) : Quote

    /** One side would be 0. */
    data object TooSmall : Quote

    /** The sum does not fit in a 64-bit number (F-16). */
    data object Overflow : Quote
}

/** Works out the side that the user did not type, and rounds it against the user (F-14, F-15). */
fun quote(
    side: Side,
    amount: Amount,
    price: Price,
): Quote {
    val usd: Long
    val btc: Long
    when (amount) {
        is Amount.Usd -> {
            usd = amount.cents.value
            if (!fits(usd, SATOSHIS_IN_1_BTC)) return Quote.Overflow
            btc = divide(usd * SATOSHIS_IN_1_BTC, price.cents, roundUp = side == Side.Sell)
        }

        is Amount.Btc -> {
            btc = amount.satoshis.value
            if (!fits(btc, price.cents)) return Quote.Overflow
            usd = divide(btc * price.cents, SATOSHIS_IN_1_BTC, roundUp = side == Side.Buy)
        }
    }
    return if (usd == 0L || btc == 0L) Quote.TooSmall else Quote.Ok(Cents(usd), Satoshis(btc))
}

/** Asked before multiplying, because a product that is too large turns into a wrong number (F-16). */
private fun fits(
    first: Long,
    second: Long,
): Boolean = first <= Long.MAX_VALUE / second

private fun divide(
    product: Long,
    divisor: Long,
    roundUp: Boolean,
): Long {
    val down = product / divisor
    return if (roundUp && product % divisor > 0) down + 1 else down
}
