package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.money.Side
import io.github.vaizakhter.papertrader.storage.OrderFilter
import io.github.vaizakhter.papertrader.storage.Reason
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HistoryScreenTest {
    // 60 orders. Order 3 is the only filled sell, 7 is a refused sell and 40 a refused buy.
    private val mixed: suspend HistoryApp.() -> Unit = {
        for (number in 1..60) {
            given(
                side = if (number == 3 || number == 7) Side.Sell else Side.Buy,
                reason = if (number == 7 || number == 40) Reason.PriceMoved else null,
            )
        }
    }

    @Test
    fun `F-64 the page opens on All with Loading and then the orders newest first`() =
        historyTest(seed = { givenBuys(3) }) {
            pages.isHeld = true

            act { openHistory() }

            assertEquals(HistoryScreen(OrderFilter.All, null, HistoryList.Loading), history)
            releaseAllPages()
            assertEquals(OrderFilter.All, history.filter)
            assertNull(running)
            assertNumbers(listOf(3, 2, 1))
            assertEquals(ListEnd.Nothing, orders.end)
        }

    @Test
    fun `F-64 the page opens on All again after another filter`() =
        historyTest(seed = mixed) {
            act { openHistory() }
            act { chooseFilter(OrderFilter.Sells) }
            assertNumbers(listOf(7, 3))
            act { closeHistory() }

            act { openHistory() }

            assertEquals(OrderFilter.All, history.filter)
            assertNumbers(60L downTo 11)
        }

    @Test
    fun `SM-7 Empty without any order`() =
        historyTest {
            act { openHistory() }

            assertEquals(HistoryList.Empty(hasAnyOrder = false), history.list)
        }

    @Test
    fun `SM-7 Empty when orders exist but none match`() =
        historyTest(seed = { givenBuys(2) }) {
            act { openHistory() }

            for (filter in listOf(OrderFilter.Sells, OrderFilter.NotFilled)) {
                act { chooseFilter(filter) }

                assertEquals(filter, history.filter)
                assertEquals(HistoryList.Empty(hasAnyOrder = true), history.list)
            }
        }

    @Test
    fun `SM-7 Failed stays until Retry and Retry shows the orders`() =
        historyTest(seed = { givenBuys(2) }) {
            pages.isFailing = true
            act { openHistory() }
            assertEquals(HistoryList.Failed, history.list)
            pages.isFailing = false
            waitUntil("2026-12-31T14:56:20Z")
            assertEquals(HistoryList.Failed, history.list)
            pages.isHeld = true

            act { retryHistory() }

            assertEquals(HistoryList.Loading, history.list)
            releaseAllPages()
            assertNumbers(listOf(2, 1))
        }

    @Test
    fun `F-40 exactly 50 orders show and no second page is requested`() =
        historyTest(seed = { givenBuys(50) }) {
            act { openHistory() }
            assertNumbers(50L downTo 1)
            val asked = pages.asked
            pages.isHeld = true

            act { rowsLeftBelow(0) }

            assertEquals(ListEnd.Nothing, orders.end)
            assertEquals(asked, pages.asked)
        }

    @Test
    fun `F-41 the next page of 51 orders loads at 10 rows left and not at 11`() =
        historyTest(seed = { givenBuys(51) }) {
            act { openHistory() }
            assertNumbers(51L downTo 2)
            pages.isHeld = true

            act { rowsLeftBelow(11) }
            assertEquals(ListEnd.Nothing, orders.end)

            act { rowsLeftBelow(10) }
            assertEquals(ListEnd.LoadingMore, orders.end)
            assertNumbers(51L downTo 2)
            releaseAllPages()
            assertNumbers(51L downTo 1)
            assertEquals(ListEnd.Nothing, orders.end)
        }

    @Test
    fun `F-43 a page that fails keeps the rows until Retry loads the same page`() =
        historyTest(seed = { givenBuys(51) }) {
            act { openHistory() }
            pages.isFailing = true
            act { rowsLeftBelow(10) }
            assertEquals(ListEnd.CouldNotLoad, orders.end)
            assertNumbers(51L downTo 2)
            pages.isFailing = false
            act { rowsLeftBelow(0) }
            waitUntil("2026-12-31T14:56:20Z")
            assertEquals(ListEnd.CouldNotLoad, orders.end)
            pages.isHeld = true

            act { retryHistory() }

            assertEquals(ListEnd.LoadingMore, orders.end)
            releaseAllPages()
            assertNumbers(51L downTo 1)
            assertEquals(ListEnd.Nothing, orders.end)
        }

    @Test
    fun `F-70 the cards follow the filter also when the match is not on the first page`() =
        historyTest(seed = mixed) {
            act { openHistory() }
            assertNumbers(60L downTo 11)

            act { chooseFilter(OrderFilter.Sells) }
            assertEquals(OrderFilter.Sells, history.filter)
            assertNumbers(listOf(7, 3))

            act { chooseFilter(OrderFilter.NotFilled) }
            assertEquals(OrderFilter.NotFilled, history.filter)
            assertNumbers(listOf(40, 7))

            act { chooseFilter(OrderFilter.Buys) }
            assertEquals(OrderFilter.Buys, history.filter)
            assertNumbers(60L downTo 11)
            act { rowsLeftBelow(10) }
            assertNumbers((60L downTo 1) - setOf(7L, 3L))

            act { chooseFilter(OrderFilter.All) }
            assertEquals(OrderFilter.All, history.filter)
            assertNumbers(60L downTo 11)
        }

    @Test
    fun `F-71 a new filter clears the cards and a late page of the old one is ignored`() =
        historyTest(seed = mixed) {
            act { openHistory() }
            pages.isHeld = true
            act { rowsLeftBelow(10) }
            assertEquals(ListEnd.LoadingMore, orders.end)

            act { chooseFilter(OrderFilter.Sells) }

            assertEquals(OrderFilter.Sells, history.filter)
            assertEquals(HistoryList.Loading, history.list)
            releaseOldestPage()
            assertEquals(HistoryList.Loading, history.list)
            releaseAllPages()
            assertNumbers(listOf(7, 3))
        }

    // F-70: a side counts filled and not filled orders.
    @Test
    fun `F-71 a saved order is added only under a filter that it matches`() {
        val buys = mapOf(null to setOf(OrderFilter.All, OrderFilter.Buys))
        val refused =
            mapOf(
                Reason.PriceMoved to
                    setOf(OrderFilter.All, OrderFilter.Buys, OrderFilter.NotFilled),
            )
        for ((reason, filters) in buys + refused) {
            for (filter in OrderFilter.entries) {
                historyTest(seed = mixed, btcSats = 1_000_000) {
                    act { openHistory() }
                    act { chooseFilter(filter) }
                    val before = numbers
                    ledger.forceReason = reason

                    trade(Side.Buy)

                    assertEquals(61, ledger.rows.size)
                    assertNumbers(if (filter in filters) listOf(61L) + before else before)
                }
            }
        }
    }

    @Test
    fun `F-42 an order saved while the next page loads is on top once and no row is missing`() =
        historyTest(seed = { givenBuys(51) }) {
            act { openHistory() }
            pages.isHeld = true
            act { rowsLeftBelow(10) }

            trade()

            assertNumbers(52L downTo 2)
            assertEquals(ListEnd.LoadingMore, orders.end)
            releaseAllPages()
            assertNumbers(52L downTo 1)
        }

    @Test
    fun `SM-7 an order saved while the first page loads is not missing`() =
        historyTest {
            pages.isHeld = true
            act { openHistory() }
            trade()

            releaseOldestPage()

            assertEquals(HistoryList.Loading, history.list)
            releaseAllPages()
            assertNumbers(listOf(1))
        }
}
