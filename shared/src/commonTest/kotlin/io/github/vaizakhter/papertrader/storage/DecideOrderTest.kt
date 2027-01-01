package io.github.vaizakhter.papertrader.storage

import io.github.vaizakhter.papertrader.money.Amount
import io.github.vaizakhter.papertrader.money.Balances
import io.github.vaizakhter.papertrader.money.Cents
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Satoshis
import io.github.vaizakhter.papertrader.money.Side
import kotlin.test.Test
import kotlin.test.assertEquals

internal class DecideOrderTest {
    private val price = Price(5_107_505)
    private val nothing = Balances(Cents(0), Satoshis(0))

    // Source: the order of `Reason` in design.md. With no balance, each amount is also too much.
    // 1 satoshi is worth 0.05 cents, and $4.99 is under the minimum.
    @Test
    fun `F-65 the first reason of the list wins when several fit`() {
        val tiny = Amount.Btc(Satoshis(1))
        val small = Amount.Usd(Cents(499))

        assertEquals(Outcome.NotFilled(Reason.PriceLost), decide(tiny, price = null))
        assertEquals(Outcome.NotFilled(Reason.TooSmall), decide(tiny, price))
        assertEquals(Outcome.NotFilled(Reason.UnderMinimum), decide(small, price))
        assertEquals(Outcome.NotFilled(Reason.PriceMoved), decide(Amount.Usd(Cents(500)), price))
    }

    private fun decide(
        amount: Amount,
        price: Price?,
    ): Outcome = decideOrder(OrderRequest("id", Side.Sell, amount, false), price, nothing)
}
