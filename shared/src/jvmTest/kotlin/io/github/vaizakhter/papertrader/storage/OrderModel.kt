package io.github.vaizakhter.papertrader.storage

import io.github.vaizakhter.papertrader.money.Amount
import io.github.vaizakhter.papertrader.money.Cents
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Quote
import io.github.vaizakhter.papertrader.money.Satoshis
import io.github.vaizakhter.papertrader.money.SecondCalculator
import io.github.vaizakhter.papertrader.money.Side
import java.math.BigInteger
import kotlin.time.Instant

/** Source: the words of B-3, F-11, F-16, F-21, F-65, F-66, M-2 and `Reason` in design.md. */
internal class OrderModel {
    var wallet = Wallet(Cents(1_000_000), Satoshis(0), lastPrice = null)
        private set
    val rows = mutableListOf<OrderRow>()

    // The spec does not say which reason comes first when an order has two, so each one passes.
    fun reasons(
        order: OrderRequest,
        price: Price?,
    ): Set<String> {
        if (price == null) return setOf("price_lost")
        if (overflows(order.amount, price)) return setOf("price_moved")
        val quote = SecondCalculator.quote(order.side, order.amount, price)
        val traded = quote as? Quote.Ok
        val notEnough =
            when (order.side) {
                Side.Buy -> (traded?.usd ?: askedUsd(order.amount)).value > wallet.usd.value
                Side.Sell -> (traded?.btc ?: askedBtc(order.amount)).value > wallet.btc.value
            }
        val exempt = order.side == Side.Sell && order.wholeBalance
        return buildSet {
            if (traded == null) add("too_small")
            if (notEnough) add("price_moved")
            if (traded != null && traded.usd.value < 500 && !exempt) add("under_minimum")
        }
    }

    fun filledRow(
        order: OrderRequest,
        price: Price,
        at: Instant,
    ): OrderRow {
        val traded = SecondCalculator.quote(order.side, order.amount, price) as Quote.Ok
        val sign = if (order.side == Side.Buy) 1 else -1
        return refusedRow(order, "", at).copy(
            status = "filled",
            reason = null,
            usd = traded.usd.value,
            btc = traded.btc.value,
            price = price.cents,
            usdAfter = wallet.usd.value - sign * traded.usd.value,
            btcAfter = wallet.btc.value + sign * traded.btc.value,
        )
    }

    fun add(row: OrderRow) {
        rows += row
        wallet = replay(listOf(row), wallet)
    }

    private fun overflows(
        amount: Amount,
        price: Price,
    ): Boolean {
        val (first, second) =
            when (amount) {
                is Amount.Usd -> amount.cents.value to 100_000_000L
                is Amount.Btc -> amount.satoshis.value to price.cents
            }
        return (BigInteger.valueOf(first) * BigInteger.valueOf(second)).bitLength() > 63
    }

    private fun askedUsd(amount: Amount) = (amount as? Amount.Usd)?.cents ?: Cents(0)

    private fun askedBtc(amount: Amount) = (amount as? Amount.Btc)?.satoshis ?: Satoshis(0)
}

internal fun replay(
    rows: List<OrderRow>,
    start: Wallet = OrderModel().wallet,
): Wallet =
    rows.filter { it.status == "filled" }.fold(start) { wallet, row ->
        val sign = if (row.side == "buy") 1 else -1
        Wallet(
            usd = Cents(wallet.usd.value - sign * checkNotNull(row.usd)),
            btc = Satoshis(wallet.btc.value + sign * checkNotNull(row.btc)),
            lastPrice =
                LastPrice(
                    Price(checkNotNull(row.price)),
                    Instant.fromEpochMilliseconds(row.at),
                ),
        )
    }
