package io.github.vaizakhter.papertrader.orders

import io.github.vaizakhter.papertrader.storage.OrderPage
import io.github.vaizakhter.papertrader.storage.SavedOrder

internal sealed interface HistoryState {
    data object Loading : HistoryState

    data class Empty(
        val hasAnyOrder: Boolean,
    ) : HistoryState

    data class Ready(
        val orders: List<SavedOrder>,
    ) : HistoryState

    data class LoadingMore(
        val orders: List<SavedOrder>,
    ) : HistoryState

    data class MoreFailed(
        val orders: List<SavedOrder>,
    ) : HistoryState

    data class End(
        val orders: List<SavedOrder>,
    ) : HistoryState

    data object Failed : HistoryState
}

internal sealed interface HistoryEvent {
    data class FirstNone(
        val hasAnyOrder: Boolean,
    ) : HistoryEvent

    data class FirstSome(
        val page: OrderPage,
    ) : HistoryEvent

    data object FirstFailed : HistoryEvent

    data object NearEnd : HistoryEvent

    data class PageOK(
        val page: OrderPage,
    ) : HistoryEvent

    data object PageFailed : HistoryEvent

    data class OrderSaved(
        val order: SavedOrder,
    ) : HistoryEvent

    data object Retry : HistoryEvent

    data object Reset : HistoryEvent
}

internal fun nextHistory(
    state: HistoryState,
    event: HistoryEvent,
): HistoryState =
    when (event) {
        is HistoryEvent.FirstNone -> {
            if (state == HistoryState.Loading) HistoryState.Empty(event.hasAnyOrder) else state
        }

        is HistoryEvent.FirstSome -> {
            if (state == HistoryState.Loading) withPage(emptyList(), event.page) else state
        }

        HistoryEvent.FirstFailed -> {
            if (state == HistoryState.Loading) HistoryState.Failed else state
        }

        HistoryEvent.NearEnd -> {
            if (state is HistoryState.Ready) HistoryState.LoadingMore(state.orders) else state
        }

        is HistoryEvent.PageOK -> {
            if (state is HistoryState.LoadingMore) withPage(state.orders, event.page) else state
        }

        HistoryEvent.PageFailed -> {
            if (state is HistoryState.LoadingMore) HistoryState.MoreFailed(state.orders) else state
        }

        is HistoryEvent.OrderSaved -> {
            withNewOrder(state, event.order)
        }

        HistoryEvent.Retry -> {
            retry(state)
        }

        HistoryEvent.Reset -> {
            HistoryState.Loading
        }
    }

private fun withPage(
    shown: List<SavedOrder>,
    page: OrderPage,
): HistoryState {
    val orders = shown + page.orders
    return if (page.hasMore) HistoryState.Ready(orders) else HistoryState.End(orders)
}

private fun withNewOrder(
    state: HistoryState,
    order: SavedOrder,
): HistoryState =
    when (state) {
        HistoryState.Loading, HistoryState.Failed -> HistoryState.Loading
        is HistoryState.Empty -> HistoryState.End(listOf(order))
        is HistoryState.Ready -> HistoryState.Ready(onTop(order, state.orders))
        is HistoryState.LoadingMore -> HistoryState.LoadingMore(onTop(order, state.orders))
        is HistoryState.MoreFailed -> HistoryState.MoreFailed(onTop(order, state.orders))
        is HistoryState.End -> HistoryState.End(onTop(order, state.orders))
    }

// The first page can already have an order whose event is still on its way.
private fun onTop(
    order: SavedOrder,
    orders: List<SavedOrder>,
): List<SavedOrder> = if (order.number > orders.first().number) listOf(order) + orders else orders

private fun retry(state: HistoryState): HistoryState =
    when (state) {
        is HistoryState.MoreFailed -> HistoryState.LoadingMore(state.orders)

        HistoryState.Failed -> HistoryState.Loading

        HistoryState.Loading,
        is HistoryState.Empty,
        is HistoryState.Ready,
        is HistoryState.LoadingMore,
        is HistoryState.End,
        -> state
    }
