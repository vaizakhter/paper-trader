package io.github.vaizakhter.papertrader.orders

import io.github.vaizakhter.papertrader.storage.OrderFilter
import io.github.vaizakhter.papertrader.storage.OrderPage
import io.github.vaizakhter.papertrader.storage.OrderPages
import io.github.vaizakhter.papertrader.storage.SavedOrder
import io.github.vaizakhter.papertrader.storage.matches
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private const val ROWS_LEFT_TO_LOAD_MORE = 10

internal class OrderHistory(
    private val pages: OrderPages,
    private val scope: CoroutineScope,
) {
    private val mutableFilter = MutableStateFlow(OrderFilter.All)
    private val mutableState = MutableStateFlow<HistoryState>(HistoryState.Loading)
    private var newestLoad = 0

    val filter: StateFlow<OrderFilter> = mutableFilter.asStateFlow()

    val state: StateFlow<HistoryState> = mutableState.asStateFlow()

    fun open() {
        mutableFilter.value = OrderFilter.All
        handle(HistoryEvent.Reset)
    }

    fun choose(filter: OrderFilter) {
        if (filter == mutableFilter.value) return
        mutableFilter.value = filter
        handle(HistoryEvent.Reset)
    }

    fun rowsLeftBelow(count: Int) {
        if (count <= ROWS_LEFT_TO_LOAD_MORE) handle(HistoryEvent.NearEnd)
    }

    fun retry() = handle(HistoryEvent.Retry)

    fun orderSaved(order: SavedOrder) {
        if (matches(order, mutableFilter.value)) handle(HistoryEvent.OrderSaved(order))
    }

    fun startOver() = handle(HistoryEvent.Reset)

    private fun handle(event: HistoryEvent) {
        val before = mutableState.value
        val after = nextHistory(before, event)
        mutableState.value = after
        val startsAgain =
            before != HistoryState.Loading ||
                event == HistoryEvent.Reset ||
                event is HistoryEvent.OrderSaved
        if (after == HistoryState.Loading && startsAgain) {
            load(::firstEvent, before = null)
        } else if (after is HistoryState.LoadingMore && before !is HistoryState.LoadingMore) {
            load(::pageEvent, before = after.orders.last().number)
        }
    }

    private fun load(
        eventOf: (OrderPage?) -> HistoryEvent,
        before: Long?,
    ) {
        val number = ++newestLoad
        val filter = mutableFilter.value
        scope.launch {
            val page = pages.page(filter, before)
            if (number == newestLoad) handle(eventOf(page))
        }
    }
}

private fun firstEvent(page: OrderPage?): HistoryEvent =
    when {
        page == null -> HistoryEvent.FirstFailed
        page.orders.isEmpty() -> HistoryEvent.FirstNone(page.hasAnyOrder)
        else -> HistoryEvent.FirstSome(page)
    }

private fun pageEvent(page: OrderPage?): HistoryEvent =
    if (page == null) HistoryEvent.PageFailed else HistoryEvent.PageOK(page)
