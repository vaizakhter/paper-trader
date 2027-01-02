package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.money.Amount
import io.github.vaizakhter.papertrader.money.Region
import io.github.vaizakhter.papertrader.money.Side
import io.github.vaizakhter.papertrader.money.btcText
import io.github.vaizakhter.papertrader.money.priceText
import io.github.vaizakhter.papertrader.money.spokenBtc
import io.github.vaizakhter.papertrader.money.timeText
import io.github.vaizakhter.papertrader.money.usdText
import io.github.vaizakhter.papertrader.orders.DayHeading
import io.github.vaizakhter.papertrader.orders.HistoryState
import io.github.vaizakhter.papertrader.orders.OrderState
import io.github.vaizakhter.papertrader.orders.dayHeading
import io.github.vaizakhter.papertrader.storage.OrderFilter
import io.github.vaizakhter.papertrader.storage.Outcome
import io.github.vaizakhter.papertrader.storage.Reason
import io.github.vaizakhter.papertrader.storage.SavedOrder
import kotlin.time.Instant

data class HistoryScreen(
    val filter: OrderFilter,
    val running: RunningOrder?,
    val list: HistoryList,
)

data class RunningOrder(
    val side: Side,
    val time: String,
    val price: String,
    val amount: String,
)

sealed interface HistoryList {
    data object Loading : HistoryList

    data class Empty(
        val hasAnyOrder: Boolean,
    ) : HistoryList

    data class Orders(
        val cards: List<OrderCard>,
        val end: ListEnd,
    ) : HistoryList

    data object Failed : HistoryList
}

enum class ListEnd { Nothing, LoadingMore, CouldNotLoad }

data class OrderCard(
    val number: Long,
    val heading: DayHeading?,
    val side: Side,
    val time: String,
    val outcome: CardOutcome,
)

sealed interface CardOutcome {
    data class Filled(
        val price: String,
        val quantity: String,
        val total: String,
        val receipt: OrderStep.Filled,
    ) : CardOutcome

    data class NotFilled(
        val amount: String,
        val reason: NotFilledReason,
        val fullTime: String,
    ) : CardOutcome
}

enum class NotFilledReason { PriceMoved, ConnectionDropped, DidNotGoThrough }

internal val OPENING_HISTORY = HistoryScreen(OrderFilter.All, null, HistoryList.Loading)

internal fun runningOrder(
    state: OrderState,
    since: Instant,
    region: Region,
): RunningOrder? {
    if (state !is OrderState.Submitting) return null
    val price = state.price ?: return null
    return RunningOrder(
        side = state.order.side,
        time = timeText(since, region),
        price = priceText(price, region),
        amount = askedText(state.order.amount, region),
    )
}

internal fun historyList(
    state: HistoryState,
    now: Instant,
    region: Region,
): HistoryList {
    fun orders(
        orders: List<SavedOrder>,
        end: ListEnd = ListEnd.Nothing,
    ) = HistoryList.Orders(cards(orders, now, region), end)
    return when (state) {
        HistoryState.Loading -> HistoryList.Loading
        is HistoryState.Empty -> HistoryList.Empty(state.hasAnyOrder)
        is HistoryState.Ready -> orders(state.orders)
        is HistoryState.End -> orders(state.orders)
        is HistoryState.LoadingMore -> orders(state.orders, ListEnd.LoadingMore)
        is HistoryState.MoreFailed -> orders(state.orders, ListEnd.CouldNotLoad)
        HistoryState.Failed -> HistoryList.Failed
    }
}

private fun cards(
    orders: List<SavedOrder>,
    now: Instant,
    region: Region,
): List<OrderCard> {
    var above: DayHeading? = null
    return orders.map { order ->
        val day = dayHeading(order.at, now, region)
        val card =
            OrderCard(
                number = order.number,
                heading = day.takeIf { it != above },
                side = order.side,
                time = timeText(order.at, region),
                outcome = cardOutcome(order, region),
            )
        above = day
        card
    }
}

private fun cardOutcome(
    order: SavedOrder,
    region: Region,
): CardOutcome =
    when (val outcome = order.outcome) {
        is Outcome.Filled -> {
            CardOutcome.Filled(
                price = priceText(outcome.price, region),
                quantity = spokenBtc(btcText(outcome.btc, region)),
                total = usdText(outcome.usd, region),
                receipt = receipt(order, outcome, region),
            )
        }

        is Outcome.NotFilled -> {
            CardOutcome.NotFilled(
                amount = askedText(order.asked, region),
                reason = notFilledReason(outcome.reason),
                fullTime = fullTimeText(order.at, region),
            )
        }
    }

private fun askedText(
    amount: Amount,
    region: Region,
): String =
    when (amount) {
        is Amount.Usd -> usdText(amount.cents, region)
        is Amount.Btc -> btcText(amount.satoshis, region)
    }

private fun notFilledReason(reason: Reason): NotFilledReason =
    when (reason) {
        Reason.PriceMoved, Reason.UnderMinimum, Reason.TooSmall -> NotFilledReason.PriceMoved
        Reason.PriceLost -> NotFilledReason.ConnectionDropped
        Reason.SaveFailed -> NotFilledReason.DidNotGoThrough
    }
