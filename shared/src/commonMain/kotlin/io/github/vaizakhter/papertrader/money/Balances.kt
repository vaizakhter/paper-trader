package io.github.vaizakhter.papertrader.money

internal const val QUARTERS_IN_ALL = 4

internal data class Balances(
    val usd: Cents,
    val btc: Satoshis,
)

internal fun balancesAfter(
    side: Side,
    trade: Quote.Ok,
    before: Balances,
): Balances? {
    val sign =
        when (side) {
            Side.Buy -> 1
            Side.Sell -> -1
        }
    val usd = before.usd.value - sign * trade.usd.value
    val btc = before.btc.value + sign * trade.btc.value
    return if (usd < 0 || btc < 0) null else Balances(Cents(usd), Satoshis(btc))
}

// The balance is divided first, because 3 times a very large one does not fit in 64 bits.
internal fun quartersOf(
    balance: Long,
    quarters: Int,
): Long =
    balance / QUARTERS_IN_ALL * quarters + balance % QUARTERS_IN_ALL * quarters / QUARTERS_IN_ALL
