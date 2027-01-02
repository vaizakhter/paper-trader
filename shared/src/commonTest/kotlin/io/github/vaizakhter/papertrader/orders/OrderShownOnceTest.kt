package io.github.vaizakhter.papertrader.orders

import kotlin.test.Test
import kotlin.test.assertEquals

/** Source: the goal in design.md, no order missing or shown twice. */
internal class OrderShownOnceTest {
    @Test
    fun `F-42 an order that the loaded page already has is not added again`() {
        val orders = savedOrders(3L downTo 1)
        val states =
            listOf(
                HistoryState.Ready(orders),
                HistoryState.LoadingMore(orders),
                HistoryState.MoreFailed(orders),
                HistoryState.End(orders),
            )

        for (state in states) {
            for (number in 1L..3L) {
                val event = HistoryEvent.OrderSaved(savedOrder(number))
                assertEquals<HistoryState>(state, nextHistory(state, event), "$state, $number")
            }
        }
    }
}
