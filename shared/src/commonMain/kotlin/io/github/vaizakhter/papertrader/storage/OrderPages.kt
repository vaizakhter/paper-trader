package io.github.vaizakhter.papertrader.storage

import io.github.vaizakhter.papertrader.money.Side

internal const val ORDERS_PER_PAGE = 50

internal enum class OrderFilter { All, Buys, Sells, NotFilled }

internal data class OrderPage(
    val orders: List<SavedOrder>,
    val hasMore: Boolean,
    val hasAnyOrder: Boolean,
)

internal interface OrderPages {
    suspend fun page(
        filter: OrderFilter,
        before: Long?,
    ): OrderPage?
}

internal fun matches(
    order: SavedOrder,
    filter: OrderFilter,
): Boolean =
    when (filter) {
        OrderFilter.All -> true
        OrderFilter.Buys -> order.side == Side.Buy
        OrderFilter.Sells -> order.side == Side.Sell
        OrderFilter.NotFilled -> order.outcome is Outcome.NotFilled
    }
