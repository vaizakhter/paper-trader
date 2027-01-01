package io.github.vaizakhter.papertrader.storage

import io.github.vaizakhter.papertrader.money.Balances
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Quote
import io.github.vaizakhter.papertrader.money.balancesAfter
import io.github.vaizakhter.papertrader.money.meetsMinimum
import io.github.vaizakhter.papertrader.money.quote

internal fun decideOrder(
    order: OrderRequest,
    price: Price?,
    balances: Balances,
): Outcome {
    if (price == null) return Outcome.NotFilled(Reason.PriceLost)
    return when (val quote = quote(order.side, order.amount, price)) {
        Quote.TooSmall -> Outcome.NotFilled(Reason.TooSmall)
        Quote.Overflow -> Outcome.NotFilled(Reason.PriceMoved)
        is Quote.Ok -> decideQuoted(order, quote, price, balances)
    }
}

private fun decideQuoted(
    order: OrderRequest,
    quote: Quote.Ok,
    price: Price,
    balances: Balances,
): Outcome {
    if (!meetsMinimum(order.side, quote.usd, order.wholeBalance)) {
        return Outcome.NotFilled(Reason.UnderMinimum)
    }
    val after =
        balancesAfter(order.side, quote, balances)
            ?: return Outcome.NotFilled(Reason.PriceMoved)
    return Outcome.Filled(quote.usd, quote.btc, price, after.usd, after.btc)
}
