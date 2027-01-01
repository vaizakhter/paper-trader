package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.money.Amount
import io.github.vaizakhter.papertrader.money.AmountUnit
import io.github.vaizakhter.papertrader.money.Balances
import io.github.vaizakhter.papertrader.money.Cents
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Region
import io.github.vaizakhter.papertrader.money.Satoshis
import io.github.vaizakhter.papertrader.money.Side
import io.github.vaizakhter.papertrader.money.amountText
import io.github.vaizakhter.papertrader.orders.Entry
import io.github.vaizakhter.papertrader.orders.OrderState
import io.github.vaizakhter.papertrader.orders.Share
import io.github.vaizakhter.papertrader.orders.Ticket
import io.github.vaizakhter.papertrader.orders.fieldText
import io.github.vaizakhter.papertrader.orders.inOtherUnit
import io.github.vaizakhter.papertrader.price.PriceStatus
import io.github.vaizakhter.papertrader.storage.Reason

data class TicketState(
    val side: Side,
    val unit: AmountUnit,
    val field: TicketNumber,
    val result: TicketNumber,
    val market: PriceCard,
    val available: String?,
    val share: Share?,
    val isOrderOn: Boolean,
    val isUnitSwitchOn: Boolean,
    val areSharesOn: Boolean,
    val problem: TicketProblem?,
)

sealed interface TicketNumber {
    data class Exact(
        val text: String,
    ) : TicketNumber

    data class About(
        val text: String,
    ) : TicketNumber

    data object NoNumber : TicketNumber
}

enum class TicketProblem {
    NothingToSpend,
    UnderMinimum,
    NotEnough,
    TooSmall,
    CheckAmount,
    PriceNotLive,
}

internal fun ticketState(
    ticket: Ticket,
    order: OrderState,
    market: PriceCard,
    livePrice: Price?,
    balances: Balances?,
    region: Region,
): TicketState {
    val available = balances?.let { ticket.available(it) }
    val hasNothing = available?.isZero() == true
    return TicketState(
        side = ticket.side,
        unit = ticket.unit,
        field = ticket.field(livePrice, region),
        result = ticket.result(livePrice, region),
        market = market,
        available = available?.let { amountText(it, region) },
        share = (ticket.entry as? Entry.Part)?.share,
        isOrderOn = order is OrderState.Ready,
        isUnitSwitchOn = livePrice != null,
        areSharesOn = livePrice != null && available != null && !hasNothing,
        problem = problem(order, market.status, hasNothing),
    )
}

private fun Ticket.available(balances: Balances): Amount =
    when (side) {
        Side.Buy -> Amount.Usd(balances.usd)
        Side.Sell -> Amount.Btc(balances.btc)
    }

private fun Ticket.field(
    livePrice: Price?,
    region: Region,
): TicketNumber =
    when (entry) {
        Entry.Nothing -> {
            TicketNumber.Exact("")
        }

        is Entry.Typed -> {
            TicketNumber.Exact(entry.text)
        }

        is Entry.Part -> {
            if (entry.amount.unit == unit) {
                TicketNumber.Exact(fieldText(entry.amount, region))
            } else {
                about(converted(entry.amount, livePrice)?.let { fieldText(it, region) })
            }
        }
    }

private fun Ticket.result(
    livePrice: Price?,
    region: Region,
): TicketNumber {
    val amount =
        when (entry) {
            Entry.Nothing -> zeroIn(unit)
            is Entry.Typed -> entry.amount
            is Entry.Part -> entry.amount
        }
    return when {
        amount == null -> TicketNumber.NoNumber
        amount.unit != unit -> TicketNumber.Exact(amountText(amount, region))
        else -> about(converted(amount, livePrice)?.let { amountText(it, region) })
    }
}

private fun Ticket.converted(
    amount: Amount,
    livePrice: Price?,
): Amount? = livePrice?.let { inOtherUnit(side, amount, it) }

private fun about(text: String?): TicketNumber =
    if (text == null) TicketNumber.NoNumber else TicketNumber.About(text)

private fun problem(
    order: OrderState,
    status: PriceStatus,
    hasNothing: Boolean,
): TicketProblem? =
    when (order) {
        OrderState.Empty -> TicketProblem.NothingToSpend.takeIf { hasNothing }

        is OrderState.Invalid -> problem(order.reason)

        is OrderState.Blocked -> TicketProblem.PriceNotLive.takeIf { status != PriceStatus.Live }

        is OrderState.Ready,
        is OrderState.Confirming,
        is OrderState.ConfirmOff,
        is OrderState.Submitting,
        is OrderState.Filled,
        is OrderState.Rejected,
        is OrderState.Unknown,
        -> null
    }

private fun problem(reason: Reason?): TicketProblem? =
    when (reason) {
        null -> TicketProblem.CheckAmount
        Reason.PriceMoved -> TicketProblem.NotEnough
        Reason.UnderMinimum -> TicketProblem.UnderMinimum
        Reason.TooSmall -> TicketProblem.TooSmall
        Reason.PriceLost -> TicketProblem.PriceNotLive
        Reason.SaveFailed -> null
    }

private val Amount.unit: AmountUnit
    get() =
        when (this) {
            is Amount.Usd -> AmountUnit.Usd
            is Amount.Btc -> AmountUnit.Btc
        }

private fun zeroIn(unit: AmountUnit): Amount =
    when (unit) {
        AmountUnit.Usd -> Amount.Usd(Cents(0))
        AmountUnit.Btc -> Amount.Btc(Satoshis(0))
    }

private fun Amount.isZero(): Boolean = this == zeroIn(unit)
