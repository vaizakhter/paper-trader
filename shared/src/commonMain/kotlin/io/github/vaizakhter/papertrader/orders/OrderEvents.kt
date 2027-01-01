package io.github.vaizakhter.papertrader.orders

import io.github.vaizakhter.papertrader.money.Amount
import io.github.vaizakhter.papertrader.money.Balances
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Side
import io.github.vaizakhter.papertrader.storage.OrderRequest
import io.github.vaizakhter.papertrader.storage.Reason
import io.github.vaizakhter.papertrader.storage.SavedOrder

internal data class OrderInput(
    val side: Side,
    val amount: Amount,
    val wholeBalance: Boolean,
) {
    fun order(id: String) = OrderRequest(id, side, amount, wholeBalance)
}

internal data class Market(
    val price: Price,
    val balances: Balances,
)

internal sealed interface OrderEvent {
    data class Review(
        val id: String,
    ) : OrderEvent

    data class Confirm(
        val price: Price?,
    ) : OrderEvent

    data class SaveOK(
        val order: SavedOrder,
    ) : OrderEvent

    data object SaveFailed : OrderEvent

    data object SaveUnknown : OrderEvent

    data class RuleFailed(
        val reason: Reason,
    ) : OrderEvent
}

internal sealed interface TicketEvent : OrderEvent {
    data object InputCleared : TicketEvent

    data class InputInvalid(
        val input: OrderInput?,
        val reason: Reason?,
    ) : TicketEvent

    data class InputValid(
        val input: OrderInput,
        val market: Market?,
    ) : TicketEvent

    data class PriceFresh(
        val market: Market,
    ) : TicketEvent

    data object PriceStale : TicketEvent

    data object Cancel : TicketEvent

    data class Dismiss(
        val keepsAmount: Boolean,
        val market: Market?,
    ) : TicketEvent
}
