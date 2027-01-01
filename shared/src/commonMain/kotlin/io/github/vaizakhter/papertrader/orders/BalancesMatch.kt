package io.github.vaizakhter.papertrader.orders

import io.github.vaizakhter.papertrader.money.Balances
import io.github.vaizakhter.papertrader.money.Quote
import io.github.vaizakhter.papertrader.money.balancesAfter
import io.github.vaizakhter.papertrader.storage.Outcome
import io.github.vaizakhter.papertrader.storage.SaveResult
import io.github.vaizakhter.papertrader.storage.SavedOrder

internal fun balancesMatch(
    before: Balances?,
    result: SaveResult,
    after: Balances?,
): Boolean =
    when (result) {
        is SaveResult.Filled -> after == expectedAfter(before, result.order)
        is SaveResult.NotFilled, SaveResult.Unknown -> after == before
    }

// A key that was saved before also comes back as filled, and then nothing may change (F-66).
private fun expectedAfter(
    before: Balances?,
    order: SavedOrder,
): Balances? {
    val trade = order.outcome
    if (before == null || trade !is Outcome.Filled) return before
    val saved = Balances(trade.usdAfter, trade.btcAfter)
    val isNew = balancesAfter(order.side, Quote.Ok(trade.usd, trade.btc), before) == saved
    return if (isNew) saved else before
}
