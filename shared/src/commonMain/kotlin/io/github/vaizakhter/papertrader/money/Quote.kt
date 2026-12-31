package io.github.vaizakhter.papertrader.money

private const val SATOSHIS_IN_1_BTC = 100_000_000L

sealed interface Quote {
    data class Ok(
        val usd: Cents,
        val btc: Satoshis,
    ) : Quote

    data object TooSmall : Quote

    data object Overflow : Quote
}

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

// A product that is too large turns into a wrong number without any error (F-16).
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
