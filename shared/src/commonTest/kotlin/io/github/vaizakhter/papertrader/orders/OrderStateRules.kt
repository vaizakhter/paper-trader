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

/** The reason of the next state, or null when this event does not check the order again. */
internal fun expectedReason(
    state: OrderState,
    event: OrderEvent,
): Reason? {
    val asked = askedIn(state)
    val market = marketOf(event)
    val isIgnored = cell(nameOf(state), nameOf(event)) == listOf("-")
    val isKept = expectedName(state, event) in listOf("Invalid", "ConfirmOff")
    if (isIgnored || !isKept || asked == null || market == null) return null
    return reasonAgainst(asked, market)
}

private fun nameFor(
    options: List<String>,
    asked: OrderInput?,
    market: Market?,
): String {
    val fits = market != null && asked != null && reasonAgainst(asked, market) == null
    val names =
        when {
            fits -> listOf("Ready", "Confirming")
            market == null -> listOf("Blocked", "ConfirmOff")
            else -> listOf("Invalid", "ConfirmOff")
        }
    return options.single { it in names }
}

private fun afterCancel(state: OrderState): String {
    if (state !is ConfirmOff) return "Ready"
    return if (state.reason == Reason.PriceLost) "Blocked" else "Invalid"
}

private fun marketOf(event: OrderEvent): Market? =
    when (event) {
        is TicketEvent.PriceFresh -> event.market

        is TicketEvent.Dismiss -> event.market

        is TicketEvent.InputCleared,
        is TicketEvent.InputInvalid,
        is TicketEvent.InputValid,
        is TicketEvent.PriceStale,
        is TicketEvent.Cancel,
        is OrderEvent.Review,
        is OrderEvent.Confirm,
        is OrderEvent.SaveOK,
        is OrderEvent.SaveFailed,
        is OrderEvent.SaveUnknown,
        is OrderEvent.RuleFailed,
        -> null
    }

private fun askedIn(state: OrderState): OrderInput? =
    when (state) {
        is Invalid -> state.input

        is OrderState.Blocked -> state.input

        is OrderState.Ready -> state.input

        is OrderState.Confirming -> inputOf(state.order)

        is ConfirmOff -> inputOf(state.order)

        is OrderState.Rejected -> inputOf(state.order)

        is OrderState.Empty,
        is OrderState.Submitting,
        is OrderState.Filled,
        is OrderState.Unknown,
        -> null
    }

internal fun inputOf(order: OrderRequest) = OrderInput(order.side, order.amount, order.wholeBalance)

/**
 * The balance rule and the $5 minimum (F-11, F-15), for sums far below the limits of a Long.
 * With two reasons the minimum comes first, as in the ledger.
 */
internal fun reasonAgainst(
    asked: OrderInput,
    market: Market,
): Reason? {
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
    return when {
        usd == 0L || btc == 0L -> Reason.TooSmall
        usd < 500 && !isExempt -> Reason.UnderMinimum
        isShort -> Reason.PriceMoved
        else -> null
    }
}
