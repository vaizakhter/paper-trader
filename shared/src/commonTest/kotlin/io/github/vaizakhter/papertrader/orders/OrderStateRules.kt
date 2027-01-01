package io.github.vaizakhter.papertrader.orders

import io.github.vaizakhter.papertrader.money.Amount
import io.github.vaizakhter.papertrader.money.Side
import io.github.vaizakhter.papertrader.orders.OrderState.ConfirmOff
import io.github.vaizakhter.papertrader.orders.OrderState.Invalid
import io.github.vaizakhter.papertrader.storage.OrderRequest
import io.github.vaizakhter.papertrader.storage.Reason

/** The name of the next state: the cell of SM-5, and for `A / B` the rules under the table. */
internal fun expectedName(
    state: OrderState,
    event: OrderEvent,
): String {
    val options = cell(nameOf(state), nameOf(event))
    val only = options.singleOrNull()
    return when {
        only == "-" -> nameOf(state)
        only != null -> only
        event is TicketEvent.Cancel -> afterCancel(state)
        event is TicketEvent.Dismiss && !event.keepsAmount -> "Empty"
        event is TicketEvent.InputValid -> if (event.market == null) "Blocked" else "Ready"
        else -> nameFor(options, askedIn(state), marketOf(event))
    }
}

private fun nameFor(
    options: List<String>,
    asked: OrderInput?,
    market: Market?,
): String {
    val fits = market != null && asked != null && reasonsAgainst(asked, market).isEmpty()
    val names =
        when {
            fits -> listOf("Ready", "Confirming")
            market == null -> listOf("Blocked", "ConfirmOff")
            else -> listOf("Invalid", "ConfirmOff")
        }
    return options.single { it in names }
}

private fun afterCancel(state: OrderState): String =
    when {
        state !is ConfirmOff -> "Ready"
        state.reason == Reason.PriceLost -> "Blocked"
        else -> "Invalid"
    }

private fun marketOf(event: OrderEvent): Market? =
    when (event) {
        is TicketEvent.PriceFresh -> event.market
        is TicketEvent.Dismiss -> event.market
        else -> null
    }

private fun askedIn(state: OrderState): OrderInput? =
    when (state) {
        is Invalid -> state.input
        is OrderState.Blocked -> state.input
        is OrderState.Ready -> state.input
        is OrderState.Confirming -> inputOf(state.order)
        is ConfirmOff -> inputOf(state.order)
        is OrderState.Rejected -> inputOf(state.order)
        else -> null
    }

internal fun inputOf(order: OrderRequest) = OrderInput(order.side, order.amount, order.wholeBalance)

/**
 * The balance rule and the $5 minimum (F-11, F-15), for sums far below the limits of a Long.
 * More than one reason can be true, and the spec does not say which one shows.
 */
internal fun reasonsAgainst(
    asked: OrderInput,
    market: Market,
): Set<Reason> {
    val cents = market.price.cents
    val (usd, btc) =
        when (val amount = asked.amount) {
            is Amount.Usd -> {
                val product = amount.cents.value * 100_000_000
                val up = if (asked.side == Side.Sell) cents - 1 else 0
                amount.cents.value to (product + up) / cents
            }

            is Amount.Btc -> {
                val up = if (asked.side == Side.Buy) 99_999_999 else 0
                (amount.satoshis.value * cents + up) / 100_000_000 to amount.satoshis.value
            }
        }
    val has = market.balances
    val isShort =
        when (asked.side) {
            Side.Buy -> usd > has.usd.value
            Side.Sell -> btc > has.btc.value
        }
    val isExempt = asked.side == Side.Sell && asked.wholeBalance
    return buildSet {
        if (usd == 0L || btc == 0L) add(Reason.TooSmall)
        if (isShort) add(Reason.PriceMoved)
        if (usd < 500 && !isExempt) add(Reason.UnderMinimum)
    }
}
