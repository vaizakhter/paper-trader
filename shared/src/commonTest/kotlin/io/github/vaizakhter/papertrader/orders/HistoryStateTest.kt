package io.github.vaizakhter.papertrader.orders

import io.github.vaizakhter.papertrader.orders.HistoryEvent.FirstFailed
import io.github.vaizakhter.papertrader.orders.HistoryEvent.FirstNone
import io.github.vaizakhter.papertrader.orders.HistoryEvent.FirstSome
import io.github.vaizakhter.papertrader.orders.HistoryEvent.NearEnd
import io.github.vaizakhter.papertrader.orders.HistoryEvent.OrderSaved
import io.github.vaizakhter.papertrader.orders.HistoryEvent.PageFailed
import io.github.vaizakhter.papertrader.orders.HistoryEvent.PageOK
import io.github.vaizakhter.papertrader.orders.HistoryEvent.Reset
import io.github.vaizakhter.papertrader.orders.HistoryEvent.Retry
import io.github.vaizakhter.papertrader.orders.HistoryState.Empty
import io.github.vaizakhter.papertrader.orders.HistoryState.End
import io.github.vaizakhter.papertrader.orders.HistoryState.Failed
import io.github.vaizakhter.papertrader.orders.HistoryState.Loading
import io.github.vaizakhter.papertrader.orders.HistoryState.LoadingMore
import io.github.vaizakhter.papertrader.orders.HistoryState.MoreFailed
import io.github.vaizakhter.papertrader.orders.HistoryState.Ready
import io.github.vaizakhter.papertrader.storage.SavedOrder
import kotlin.test.Test
import kotlin.test.assertEquals

internal class HistoryStateTest {
    // Copied from the table of SM-7.
    private val table =
        """
        |State|FirstNone|FirstSome|FirstFailed|NearEnd|PageOK|PageFailed|OrderSaved|Retry|Reset|
        | Loading | Empty | Ready / End | Failed | - | - | - | Loading | - | Loading |
        | Empty | - | - | - | - | - | - | End | - | Loading |
        | Ready | - | - | - | LoadingMore | - | - | Ready | - | Loading |
        | LoadingMore | - | - | - | - | Ready / End | MoreFailed | LoadingMore | - | Loading |
        | MoreFailed | - | - | - | - | - | - | MoreFailed | LoadingMore | Loading |
        | End | - | - | - | - | - | - | End | - | Loading |
        | Failed | - | - | - | - | - | - | Loading | Loading | Loading |
        """.trimIndent().lines().map { line ->
            line.trim('|', ' ').split("|").map { it.trim() }
        }

    private class Case(
        val event: HistoryEvent,
        val hasMore: Boolean = false,
        val hasAnyOrder: Boolean = false,
        val rowsAfter: (List<SavedOrder>) -> List<SavedOrder> = { it },
    )

    // Newest first: a page goes below the rows and a new order goes on top.
    private val cases =
        mapOf(
            "FirstNone" to
                listOf(false, true).map { Case(FirstNone(it), hasAnyOrder = it) },
            "FirstSome" to
                listOf(false, true).map { more ->
                    Case(FirstSome(page(58L downTo 57, more)), hasMore = more) {
                        savedOrders(58L downTo 57)
                    }
                },
            "FirstFailed" to listOf(Case(FirstFailed)),
            "NearEnd" to listOf(Case(NearEnd)),
            "PageOK" to
                listOf(false, true).map { more ->
                    Case(PageOK(page(58L downTo 57, more)), hasMore = more) {
                        it + savedOrders(58L downTo 57)
                    }
                },
            "PageFailed" to listOf(Case(PageFailed)),
            "OrderSaved" to
                listOf(
                    Case(OrderSaved(savedOrder(61))) { listOf(savedOrder(61)) + it },
                ),
            "Retry" to listOf(Case(Retry)),
            "Reset" to listOf(Case(Reset)),
        )

    private val rows = savedOrders(60L downTo 59)

    private val states =
        mapOf(
            "Loading" to listOf(Loading),
            "Empty" to listOf(Empty(hasAnyOrder = false), Empty(hasAnyOrder = true)),
            "Ready" to listOf(Ready(rows)),
            "LoadingMore" to listOf(LoadingMore(rows)),
            "MoreFailed" to listOf(MoreFailed(rows)),
            "End" to listOf(End(rows)),
            "Failed" to listOf(Failed),
        )

    private val withRows = setOf("Ready", "LoadingMore", "MoreFailed", "End")

    @Test
    fun `SM-7 every event in every state gives the state and rows of the table`() {
        val events = table.first().drop(1)
        assertEquals(cases.keys.toList(), events)
        assertEquals(states.keys.toList(), table.drop(1).map { it.first() })

        for (line in table.drop(1)) {
            val name = line.first()
            events.zip(line.drop(1)).forEach { (event, cell) ->
                for (state in states.getValue(name)) {
                    for (case in cases.getValue(event)) {
                        val before = if (name in withRows) rows else emptyList()
                        val expected = if (cell == "-") state else expected(cell, case, before)

                        assertEquals(expected, nextHistory(state, case.event), "$event in $state")
                    }
                }
            }
        }
    }

    private fun expected(
        cell: String,
        case: Case,
        before: List<SavedOrder>,
    ): HistoryState {
        val after = case.rowsAfter(before)
        val possible =
            mapOf(
                "Loading" to Loading,
                "Empty" to Empty(case.hasAnyOrder),
                "Ready" to Ready(after),
                "LoadingMore" to LoadingMore(after),
                "MoreFailed" to MoreFailed(after),
                "End" to End(after),
                "Failed" to Failed,
                // F-40: Ready if the 51st order exists, otherwise End.
                "Ready / End" to if (case.hasMore) Ready(after) else End(after),
            )
        return possible.getValue(cell)
    }
}
