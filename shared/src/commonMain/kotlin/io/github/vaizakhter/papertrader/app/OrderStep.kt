package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.money.Amount
import io.github.vaizakhter.papertrader.money.Balances
import io.github.vaizakhter.papertrader.money.Cents
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Quote
import io.github.vaizakhter.papertrader.money.Region
import io.github.vaizakhter.papertrader.money.Satoshis
import io.github.vaizakhter.papertrader.money.Side
import io.github.vaizakhter.papertrader.money.balancesAfter
import io.github.vaizakhter.papertrader.money.btcText
import io.github.vaizakhter.papertrader.money.dateText
import io.github.vaizakhter.papertrader.money.priceText
import io.github.vaizakhter.papertrader.money.quote
import io.github.vaizakhter.papertrader.money.timeWithSecondsText
import io.github.vaizakhter.papertrader.money.usdText
import io.github.vaizakhter.papertrader.orders.Market
import io.github.vaizakhter.papertrader.orders.OrderState
import io.github.vaizakhter.papertrader.storage.OrderRequest
import io.github.vaizakhter.papertrader.storage.Outcome
import io.github.vaizakhter.papertrader.storage.Reason
import io.github.vaizakhter.papertrader.storage.SavedOrder

private const val DATE_TIME_SEPARATOR = ", "

internal sealed interface OrderStep {
    data class Confirm(
        val side: Side,
        val market: PriceCard,
        val quantity: TicketNumber,
        val total: TicketNumber,
        val usdAfter: TicketNumber?,
        val btcAfter: TicketNumber?,
        val isConfirmOn: Boolean,
        val isPlacing: Boolean,
        val problem: OrderProblem?,
    ) : OrderStep

    data class Filled(
        val side: Side,
        val quantity: String,
        val price: String,
        val total: String,
        val time: String,
        val usd: String,
        val btc: String,
    ) : OrderStep

    data class Failed(
        val problem: OrderProblem,
        val balances: BalanceTexts?,
    ) : OrderStep
}

internal sealed interface OrderProblem {
    data class Short(
        val missing: String,
    ) : OrderProblem

    data object UnderMinimum : OrderProblem

    data object TooSmall : OrderProblem

    data object PriceNotLive : OrderProblem

    data object SaveFailed : OrderProblem

    data object NotSure : OrderProblem
}

internal data class BalanceTexts(
    val usd: String,
    val btc: String,
)

internal fun OrderState.showsTicket(): Boolean =
    when (this) {
        OrderState.Empty, is OrderState.Invalid, is OrderState.Blocked, is OrderState.Ready -> true

        is OrderState.Confirming, is OrderState.ConfirmOff, is OrderState.Submitting,
        is OrderState.Filled, is OrderState.Rejected, is OrderState.Unknown,
        -> false
    }

internal fun OrderState.isResult(): Boolean =
    when (this) {
        is OrderState.Filled, is OrderState.Rejected, is OrderState.Unknown -> true

        OrderState.Empty, is OrderState.Invalid, is OrderState.Blocked, is OrderState.Ready,
        is OrderState.Confirming, is OrderState.ConfirmOff, is OrderState.Submitting,
        -> false
    }

internal fun confirmStep(
    order: OrderRequest,
    reason: Reason?,
    isPlacing: Boolean,
    price: Price?,
    market: Market?,
    balances: Balances?,
    card: PriceCard,
    region: Region,
): OrderStep.Confirm {
    val priced = price?.let { quote(order.side, order.amount, it) } as? Quote.Ok
    val fromUsd = order.amount is Amount.Usd
    val btc = priced?.btc ?: (order.amount as? Amount.Btc)?.satoshis
    val usd = priced?.usd ?: (order.amount as? Amount.Usd)?.cents
    val after =
        if (priced != null && balances != null) {
            balancesAfter(order.side, priced, balances)
        } else {
            null
        }
    val quantity =
        btc?.let { signedAmount(order.side == Side.Buy, btcText(it, region), !fromUsd) }
            ?: TicketNumber.NoNumber
    val total =
        usd?.let { signedAmount(order.side == Side.Sell, usdText(it, region), fromUsd) }
            ?: TicketNumber.NoNumber
    return OrderStep.Confirm(
        side = order.side,
        market = card,
        quantity = quantity,
        total = total,
        usdAfter = after?.let { number(fromUsd, usdText(it.usd, region)) },
        btcAfter = after?.let { number(!fromUsd, btcText(it.btc, region)) },
        isConfirmOn = reason == null && !isPlacing,
        isPlacing = isPlacing,
        problem =
            reason?.let {
                problemFor(it, order, market?.price ?: price, balances, region)
            },
    )
}

internal fun resultStep(
    state: OrderState,
    balances: Balances?,
    confirmPrice: Price?,
    market: Market?,
    region: Region,
): OrderStep? =
    when (state) {
        is OrderState.Filled -> {
            filledStep(state.order, balances, confirmPrice ?: market?.price, region)
        }

        is OrderState.Rejected -> {
            OrderStep.Failed(
                problem =
                    problemFor(
                        state.reason,
                        state.order,
                        confirmPrice ?: market?.price,
                        balances ?: market?.balances,
                        region,
                    ),
                balances = balanceTexts(balances ?: market?.balances, region),
            )
        }

        is OrderState.Unknown -> {
            OrderStep.Failed(OrderProblem.NotSure, null)
        }

        OrderState.Empty, is OrderState.Invalid, is OrderState.Blocked, is OrderState.Ready,
        is OrderState.Confirming, is OrderState.ConfirmOff, is OrderState.Submitting,
        -> {
            null
        }
    }

private fun filledStep(
    saved: SavedOrder,
    balances: Balances?,
    price: Price?,
    region: Region,
): OrderStep =
    when (val outcome = saved.outcome) {
        is Outcome.Filled -> {
            OrderStep.Filled(
                side = saved.side,
                quantity = signed(saved.side == Side.Buy, btcText(outcome.btc, region)),
                price = priceText(outcome.price, region),
                total = signed(saved.side == Side.Sell, usdText(outcome.usd, region)),
                time =
                    dateText(saved.at, region) + DATE_TIME_SEPARATOR +
                        timeWithSecondsText(saved.at, region),
                usd = usdText(outcome.usdAfter, region),
                btc = btcText(outcome.btcAfter, region),
            )
        }

        is Outcome.NotFilled -> {
            val order = OrderRequest(saved.id, saved.side, saved.asked, wholeBalance = false)
            OrderStep.Failed(
                problem = problemFor(outcome.reason, order, price, balances, region),
                balances = balanceTexts(balances, region),
            )
        }
    }

private fun number(
    exact: Boolean,
    text: String,
): TicketNumber = if (exact) TicketNumber.Exact(text) else TicketNumber.About(text)

private fun signedAmount(
    plus: Boolean,
    text: String,
    exact: Boolean,
): TicketNumber = number(exact, signed(plus, text))

private fun signed(
    plus: Boolean,
    text: String,
): String = (if (plus) "+" else "-") + text

private fun problemFor(
    reason: Reason,
    order: OrderRequest,
    price: Price?,
    balances: Balances?,
    region: Region,
): OrderProblem =
    when (reason) {
        Reason.PriceMoved -> OrderProblem.Short(shortText(order, price, balances, region))
        Reason.UnderMinimum -> OrderProblem.UnderMinimum
        Reason.TooSmall -> OrderProblem.TooSmall
        Reason.PriceLost -> OrderProblem.PriceNotLive
        Reason.SaveFailed -> OrderProblem.SaveFailed
    }

private fun shortText(
    order: OrderRequest,
    price: Price?,
    balances: Balances?,
    region: Region,
): String {
    val ok = if (price != null) quote(order.side, order.amount, price) as? Quote.Ok else null
    val missing =
        when {
            ok == null || balances == null -> 0L
            order.side == Side.Buy -> ok.usd.value - balances.usd.value
            else -> ok.btc.value - balances.btc.value
        }
    val amount = missing.coerceAtLeast(0L)
    return when (order.side) {
        Side.Buy -> usdText(Cents(amount), region)
        Side.Sell -> btcText(Satoshis(amount), region)
    }
}

private fun balanceTexts(
    balances: Balances?,
    region: Region,
): BalanceTexts? = balances?.let { BalanceTexts(usdText(it.usd, region), btcText(it.btc, region)) }

data class ConfirmView(
    val side: Side,
    val market: PriceCard,
    val quantity: TicketNumber,
    val total: TicketNumber,
    val usdAfter: TicketNumber?,
    val btcAfter: TicketNumber?,
    val isConfirmOn: Boolean,
    val isPlacing: Boolean,
    val problem: ConfirmProblem?,
)

data class ConfirmProblem(
    val kind: ConfirmProblemKind,
    val missing: String,
)

enum class ConfirmProblemKind {
    Short,
    UnderMinimum,
    TooSmall,
    PriceNotLive,
    SaveFailed,
    NotSure,
}

data class OrderEnd(
    val isFilled: Boolean,
    val side: Side?,
)

data class OrderBanner(
    val isFilled: Boolean,
    val side: Side?,
    val quantity: String,
    val price: String,
    val problem: ConfirmProblemKind?,
    val missing: String,
)

internal fun confirmView(step: OrderStep.Confirm): ConfirmView =
    ConfirmView(
        side = step.side,
        market = step.market,
        quantity = step.quantity,
        total = step.total,
        usdAfter = step.usdAfter,
        btcAfter = step.btcAfter,
        isConfirmOn = step.isConfirmOn,
        isPlacing = step.isPlacing,
        problem =
            step.problem?.let {
                ConfirmProblem(problemKind(it), (it as? OrderProblem.Short)?.missing ?: "")
            },
    )

private fun problemKind(problem: OrderProblem): ConfirmProblemKind =
    when (problem) {
        is OrderProblem.Short -> ConfirmProblemKind.Short
        OrderProblem.UnderMinimum -> ConfirmProblemKind.UnderMinimum
        OrderProblem.TooSmall -> ConfirmProblemKind.TooSmall
        OrderProblem.PriceNotLive -> ConfirmProblemKind.PriceNotLive
        OrderProblem.SaveFailed -> ConfirmProblemKind.SaveFailed
        OrderProblem.NotSure -> ConfirmProblemKind.NotSure
    }

internal fun orderEnd(step: OrderStep): OrderEnd? =
    when (step) {
        is OrderStep.Filled -> OrderEnd(isFilled = true, side = step.side)
        is OrderStep.Failed -> OrderEnd(isFilled = false, side = null)
        is OrderStep.Confirm -> null
    }

internal fun orderBanner(step: OrderStep?): OrderBanner? =
    when (step) {
        is OrderStep.Filled -> {
            OrderBanner(
                isFilled = true,
                side = step.side,
                quantity = step.quantity,
                price = step.price,
                problem = null,
                missing = "",
            )
        }

        is OrderStep.Failed -> {
            OrderBanner(
                isFilled = false,
                side = null,
                quantity = "",
                price = "",
                problem = problemKind(step.problem),
                missing = (step.problem as? OrderProblem.Short)?.missing ?: "",
            )
        }

        is OrderStep.Confirm, null -> {
            null
        }
    }
