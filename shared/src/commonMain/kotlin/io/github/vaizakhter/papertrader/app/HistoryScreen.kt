package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.money.Side
import io.github.vaizakhter.papertrader.orders.DayHeading
import io.github.vaizakhter.papertrader.storage.OrderFilter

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
