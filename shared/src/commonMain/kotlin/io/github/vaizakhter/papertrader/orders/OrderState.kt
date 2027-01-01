package io.github.vaizakhter.papertrader.orders

import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.storage.OrderRequest
import io.github.vaizakhter.papertrader.storage.Outcome
import io.github.vaizakhter.papertrader.storage.Reason
import io.github.vaizakhter.papertrader.storage.SavedOrder
import io.github.vaizakhter.papertrader.storage.decideOrder

private const val NO_KEY_YET = ""

internal sealed interface OrderState {
    data object Empty : OrderState

    data class Invalid(
        val input: OrderInput?,
        val reason: Reason?,
    ) : OrderState

    data class Blocked(
        val input: OrderInput,
    ) : OrderState

    data class Ready(
        val input: OrderInput,
    ) : OrderState

    data class Confirming(
        val order: OrderRequest,
    ) : OrderState

    data class ConfirmOff(
        val order: OrderRequest,
        val reason: Reason,
    ) : OrderState

    data class Submitting(
        val order: OrderRequest,
        val price: Price?,
    ) : OrderState

    data class Filled(
        val order: SavedOrder,
    ) : OrderState

    data class Rejected(
        val order: OrderRequest,
        val reason: Reason,
    ) : OrderState

    data class Unknown(
        val order: OrderRequest,
    ) : OrderState
}

internal fun nextOrderState(
    state: OrderState,
    event: OrderEvent,
): OrderState =
    when (state) {
        OrderState.Empty -> nextInTicket(state, input = null, event)
        is OrderState.Invalid -> nextInTicket(state, state.input, event)
        is OrderState.Blocked -> nextInTicket(state, state.input, event)
        is OrderState.Ready -> nextInTicket(state, state.input, event)
        is OrderState.Confirming -> nextInPopup(state, state.order, event)
        is OrderState.ConfirmOff -> nextInPopup(state, state.order, event)
        is OrderState.Submitting -> afterSave(state, state.order, event)
        is OrderState.Unknown -> dismissed(event) ?: afterSave(state, state.order, event)
        is OrderState.Filled -> dismissed(event) ?: state
        is OrderState.Rejected -> afterRejected(state, event)
    }

private fun nextInTicket(
    state: OrderState,
    input: OrderInput?,
    event: OrderEvent,
): OrderState =
    when (event) {
        TicketEvent.InputCleared -> {
            OrderState.Empty
        }

        is TicketEvent.InputInvalid -> {
            OrderState.Invalid(event.input, event.reason)
        }

        is TicketEvent.InputValid -> {
            if (event.market == null || state is OrderState.Blocked) {
                OrderState.Blocked(event.input)
            } else {
                OrderState.Ready(event.input)
            }
        }

        is TicketEvent.PriceFresh -> {
            if (input == null) state else ticketFor(input, event.market)
        }

        TicketEvent.PriceStale -> {
            if (state is OrderState.Ready) OrderState.Blocked(state.input) else state
        }

        is OrderEvent.Review -> {
            if (state is OrderState.Ready) {
                OrderState.Confirming(state.input.order(event.id))
            } else {
                state
            }
        }

        is OrderEvent.Confirm,
        TicketEvent.Cancel,
        is OrderEvent.SaveOK,
        OrderEvent.SaveFailed,
        OrderEvent.SaveUnknown,
        is OrderEvent.RuleFailed,
        is TicketEvent.Dismiss,
        -> {
            state
        }
    }

private fun nextInPopup(
    state: OrderState,
    order: OrderRequest,
    event: OrderEvent,
): OrderState =
    when (event) {
        is TicketEvent.PriceFresh -> {
            popupFor(order, event.market)
        }

        TicketEvent.PriceStale -> {
            OrderState.ConfirmOff(order, Reason.PriceLost)
        }

        is OrderEvent.Confirm -> {
            if (state is OrderState.Confirming) OrderState.Submitting(order, event.price) else state
        }

        TicketEvent.Cancel -> {
            cancelled(order, (state as? OrderState.ConfirmOff)?.reason)
        }

        TicketEvent.InputCleared,
        is TicketEvent.InputInvalid,
        is TicketEvent.InputValid,
        is OrderEvent.Review,
        is OrderEvent.SaveOK,
        OrderEvent.SaveFailed,
        OrderEvent.SaveUnknown,
        is OrderEvent.RuleFailed,
        is TicketEvent.Dismiss,
        -> {
            state
        }
    }

private fun afterSave(
    state: OrderState,
    order: OrderRequest,
    event: OrderEvent,
): OrderState =
    when (event) {
        is OrderEvent.SaveOK -> OrderState.Filled(event.order)

        OrderEvent.SaveFailed -> OrderState.Rejected(order, Reason.SaveFailed)

        OrderEvent.SaveUnknown -> OrderState.Unknown(order)

        is OrderEvent.RuleFailed -> OrderState.Rejected(order, event.reason)

        is TicketEvent,
        is OrderEvent.Review,
        is OrderEvent.Confirm,
        -> state
    }

private fun dismissed(event: OrderEvent): OrderState? =
    if (event is TicketEvent.Dismiss) OrderState.Empty else null

private fun afterRejected(
    state: OrderState.Rejected,
    event: OrderEvent,
): OrderState {
    if (event !is TicketEvent.Dismiss) return state
    val input = state.order.input()
    return when {
        !event.keepsAmount -> OrderState.Empty
        event.market == null -> OrderState.Blocked(input)
        else -> ticketFor(input, event.market)
    }
}

private fun cancelled(
    order: OrderRequest,
    reason: Reason?,
): OrderState =
    when (reason) {
        null -> OrderState.Ready(order.input())

        Reason.PriceLost -> OrderState.Blocked(order.input())

        Reason.PriceMoved,
        Reason.UnderMinimum,
        Reason.TooSmall,
        Reason.SaveFailed,
        -> OrderState.Invalid(order.input(), reason)
    }

private fun ticketFor(
    input: OrderInput,
    market: Market,
): OrderState {
    val reason = reasonAgainst(input.order(NO_KEY_YET), market)
    return if (reason == null) OrderState.Ready(input) else OrderState.Invalid(input, reason)
}

private fun popupFor(
    order: OrderRequest,
    market: Market,
): OrderState {
    val reason = reasonAgainst(order, market)
    return if (reason == null) {
        OrderState.Confirming(order)
    } else {
        OrderState.ConfirmOff(order, reason)
    }
}

private fun reasonAgainst(
    order: OrderRequest,
    market: Market,
): Reason? =
    when (val outcome = decideOrder(order, market.price, market.balances)) {
        is Outcome.Filled -> null
        is Outcome.NotFilled -> outcome.reason
    }

private fun OrderRequest.input() = OrderInput(side, amount, wholeBalance)
