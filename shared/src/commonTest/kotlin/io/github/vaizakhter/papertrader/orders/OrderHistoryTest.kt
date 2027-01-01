package io.github.vaizakhter.papertrader.orders

import io.github.vaizakhter.papertrader.money.Side
import io.github.vaizakhter.papertrader.orders.HistoryState.Empty
import io.github.vaizakhter.papertrader.orders.HistoryState.End
import io.github.vaizakhter.papertrader.orders.HistoryState.Failed
import io.github.vaizakhter.papertrader.orders.HistoryState.Loading
import io.github.vaizakhter.papertrader.orders.HistoryState.LoadingMore
import io.github.vaizakhter.papertrader.orders.HistoryState.MoreFailed
import io.github.vaizakhter.papertrader.orders.HistoryState.Ready
import io.github.vaizakhter.papertrader.storage.OrderFilter
import io.github.vaizakhter.papertrader.storage.OrderFilter.All
import io.github.vaizakhter.papertrader.storage.OrderFilter.Buys
import io.github.vaizakhter.papertrader.storage.OrderFilter.NotFilled
import io.github.vaizakhter.papertrader.storage.OrderFilter.Sells
import io.github.vaizakhter.papertrader.storage.OrderPage
import io.github.vaizakhter.papertrader.storage.OrderPages
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours

// A wait that cannot be cancelled, so a late reply really arrives (F-44).
private class HeldPages : OrderPages {
    val asked = mutableListOf<Pair<OrderFilter, Long?>>()
    val replies = mutableListOf<Continuation<OrderPage?>>()

    override suspend fun page(
        filter: OrderFilter,
        before: Long?,
    ): OrderPage? =
        suspendCoroutine {
            asked += filter to before
            replies += it
        }
}

@OptIn(ExperimentalCoroutinesApi::class)
private class Screen(
    private val test: TestScope,
) {
    val pages = HeldPages()
    val history = OrderHistory(pages, test.backgroundScope)
    val state get() = history.state.value
    val asked get() = pages.asked.toList()

    fun act(action: OrderHistory.() -> Unit) {
        history.action()
        test.runCurrent()
    }

    fun reply(
        load: Int,
        page: OrderPage?,
    ) {
        assertTrue(load in pages.replies.indices, "Page load $load was never asked for")
        pages.replies[load].resume(page)
        test.runCurrent()
    }

    fun waitOneHour() {
        test.advanceTimeBy(1.hours)
        test.runCurrent()
    }
}

internal class OrderHistoryTest {
    private val first = page(200L downTo 151, hasMore = true)
    private val second = page(150L downTo 101, hasMore = true)
    private val short = page(20L downTo 1, hasMore = false)

    private val reach: Map<HistoryState, Screen.() -> Unit> =
        mapOf(
            Loading to { act { open() } },
            Empty(hasAnyOrder = true) to {
                act { open() }
                reply(0, emptyPage(hasAnyOrder = true))
            },
            Ready(first.orders) to { openFirst() },
            LoadingMore(first.orders) to { loadSecond() },
            MoreFailed(first.orders) to { failSecond() },
            End(short.orders) to {
                act { open() }
                reply(0, short)
            },
            Failed to {
                act { open() }
                reply(0, null)
            },
        )

    private fun Screen.openFirst() {
        act { open() }
        reply(0, first)
    }

    private fun Screen.loadSecond() {
        openFirst()
        act { rowsLeftBelow(10) }
    }

    private fun Screen.failSecond() {
        loadSecond()
        reply(1, null)
    }

    private fun TestScope.inEveryState(check: Screen.(HistoryState) -> Unit) {
        for ((state, steps) in reach) {
            val screen = Screen(this)
            screen.steps()
            assertEquals(state, screen.state)
            screen.check(state)
        }
    }

    @Test
    fun `F-64 the page opens with the first page of All`() =
        runTest {
            val screen = Screen(this)
            assertEquals(Loading, screen.state)

            screen.act { open() }

            assertEquals(Loading, screen.state)
            assertEquals(All, screen.history.filter.value)
            assertEquals(listOf<Pair<OrderFilter, Long?>>(All to null), screen.asked)
        }

    @Test
    fun `F-64 the page opens with All again after another filter`() =
        runTest {
            val screen = Screen(this)
            screen.openFirst()
            screen.act { choose(Sells) }
            screen.reply(1, short)

            screen.act { open() }

            assertEquals(Loading, screen.state)
            assertEquals(All, screen.history.filter.value)
            assertEquals(All to null, screen.asked.last())
            screen.reply(2, first)
            assertEquals(Ready(first.orders), screen.state)
        }

    @Test
    fun `SM-7 the first reply gives Empty or Ready or End or Failed`() =
        runTest {
            val expected =
                listOf(
                    emptyPage(hasAnyOrder = false) to Empty(hasAnyOrder = false),
                    emptyPage(hasAnyOrder = true) to Empty(hasAnyOrder = true),
                    first to Ready(first.orders),
                    short to End(short.orders),
                    null to Failed,
                )
            for ((reply, state) in expected) {
                val screen = Screen(this)
                screen.act { open() }
                screen.reply(0, reply)
                assertEquals(state, screen.state)
            }
        }

    @Test
    fun `F-41 the next page loads at 10 rows left and not at 11`() =
        runTest {
            val screen = Screen(this)
            screen.openFirst()

            screen.act { rowsLeftBelow(11) }
            assertEquals(Ready(first.orders), screen.state)
            assertEquals(1, screen.asked.size)

            screen.act { rowsLeftBelow(10) }
            assertEquals(LoadingMore(first.orders), screen.state)
            assertEquals(listOf(All to null, All to 151L), screen.asked)
        }

    @Test
    fun `F-41 a fast scroll past the limit also loads the next page`() =
        runTest {
            val screen = Screen(this)
            screen.openFirst()

            screen.act { rowsLeftBelow(0) }

            assertEquals(listOf(All to null, All to 151L), screen.asked)
        }

    @Test
    fun `F-41 only one page loads at a time`() =
        runTest {
            val screen = Screen(this)
            screen.openFirst()

            screen.act {
                rowsLeftBelow(10)
                rowsLeftBelow(9)
            }
            screen.act { rowsLeftBelow(0) }
            assertEquals(2, screen.asked.size)

            screen.reply(1, second)
            assertEquals(Ready(first.orders + second.orders), screen.state)
            screen.act { rowsLeftBelow(10) }
            assertEquals(All to 101L, screen.asked.last())
            screen.reply(2, page(100L downTo 99, hasMore = false))
            assertEquals(End(savedOrders(200L downTo 99)), screen.state)
            assertEquals(3, screen.asked.size)
        }

    @Test
    fun `F-41 few rows left loads nothing in any state but Ready`() =
        runTest {
            inEveryState { state ->
                val before = asked.size
                act { rowsLeftBelow(0) }

                val loads = state is Ready
                assertEquals(if (loads) LoadingMore(first.orders) else state, this.state)
                assertEquals(if (loads) before + 1 else before, asked.size, "$state")
            }
        }

    @Test
    fun `F-42 a new order goes on top without loading`() =
        runTest {
            val new = savedOrder(201)
            inEveryState { state ->
                val before = asked.size
                act { orderSaved(new) }

                val (expected, loads) =
                    when (state) {
                        Loading, Failed -> Loading to 1
                        is Empty -> End(listOf(new)) to 0
                        is Ready -> Ready(listOf(new) + state.orders) to 0
                        is LoadingMore -> LoadingMore(listOf(new) + state.orders) to 0
                        is MoreFailed -> MoreFailed(listOf(new) + state.orders) to 0
                        is End -> End(listOf(new) + state.orders) to 0
                    }
                assertEquals(expected, this.state)
                assertEquals(before + loads, asked.size, "$state")
            }
        }

    @Test
    fun `F-33 a new order does not move the next page`() =
        runTest {
            val screen = Screen(this)
            screen.openFirst()
            screen.act { orderSaved(savedOrder(201)) }
            screen.act { rowsLeftBelow(10) }
            assertEquals(All to 151L, screen.asked.last())
            screen.act { orderSaved(savedOrder(202)) }

            screen.reply(1, second)

            assertEquals(Ready(savedOrders(202L downTo 101)), screen.state)
        }

    @Test
    fun `SM-7 a new order during the first load starts that load again`() =
        runTest {
            val screen = Screen(this)
            screen.act { open() }

            screen.act { orderSaved(savedOrder(201)) }

            assertEquals(listOf<Pair<OrderFilter, Long?>>(All to null, All to null), screen.asked)
            screen.reply(0, first)
            assertEquals(Loading, screen.state)
            val withNew = page(201L downTo 152, hasMore = true)
            screen.reply(1, withNew)
            assertEquals(Ready(withNew.orders), screen.state)
        }

    @Test
    fun `F-43 a page that fails keeps the rows and is not tried again by itself`() =
        runTest {
            val screen = Screen(this)
            screen.loadSecond()

            screen.reply(1, null)

            assertEquals(MoreFailed(first.orders), screen.state)
            screen.act { rowsLeftBelow(0) }
            screen.waitOneHour()
            assertEquals(MoreFailed(first.orders), screen.state)
            assertEquals(2, screen.asked.size)
        }

    @Test
    fun `F-43 Retry asks once for the same page also after a new order`() =
        runTest {
            val screen = Screen(this)
            screen.failSecond()
            screen.act { orderSaved(savedOrder(201)) }

            screen.act {
                retry()
                retry()
            }

            assertEquals(LoadingMore(savedOrders(201L downTo 151)), screen.state)
            assertEquals(listOf(All to null, All to 151L, All to 151L), screen.asked)
            screen.reply(2, null)
            assertEquals(MoreFailed(savedOrders(201L downTo 151)), screen.state)
            screen.act { retry() }
            screen.reply(3, second)
            assertEquals(Ready(savedOrders(201L downTo 101)), screen.state)
        }

    @Test
    fun `SM-7 Retry after a failed first page asks once for the first page of the filter`() =
        runTest {
            val screen = Screen(this)
            screen.openFirst()
            screen.act { choose(Buys) }
            screen.reply(1, null)
            assertEquals(Failed, screen.state)
            screen.waitOneHour()
            assertEquals(2, screen.asked.size)

            screen.act {
                retry()
                retry()
            }

            assertEquals(Loading, screen.state)
            assertEquals(listOf(All to null, Buys to null, Buys to null), screen.asked)
            screen.reply(2, short)
            assertEquals(End(short.orders), screen.state)
        }

    @Test
    fun `SM-7 Retry does nothing when nothing failed`() =
        runTest {
            inEveryState { state ->
                if (state is MoreFailed || state is Failed) return@inEveryState
                val before = asked.size
                act { retry() }

                assertEquals(state, this.state)
                assertEquals(before, asked.size, "$state")
            }
        }

    @Test
    fun `F-44 starting over loads the first page again in every state`() =
        runTest {
            inEveryState { state ->
                val before = asked.size
                act { startOver() }

                assertEquals(Loading, this.state)
                assertEquals(before + 1, asked.size, "$state")
                assertEquals(All to null, asked.last())
                reply(before, short)
                assertEquals(End(short.orders), this.state)
            }
        }

    @Test
    fun `F-44 starting over keeps the filter`() =
        runTest {
            val screen = Screen(this)
            screen.openFirst()
            screen.act { choose(Sells) }

            screen.act { startOver() }

            assertEquals(Sells, screen.history.filter.value)
            assertEquals(Sells to null, screen.asked.last())
        }

    @Test
    fun `F-44 a late reply is ignored before and after the new one`() =
        runTest {
            for (late in listOf(second, emptyPage(hasAnyOrder = false), null)) {
                for (lateComesFirst in listOf(true, false)) {
                    for (start in listOf<Screen.() -> Unit>({ act { open() } }, { loadSecond() })) {
                        val screen = Screen(this)
                        screen.start()
                        val old = screen.asked.size - 1
                        screen.act { startOver() }

                        if (lateComesFirst) {
                            screen.reply(old, late)
                            assertEquals(Loading, screen.state)
                        }
                        screen.reply(old + 1, short)
                        assertEquals(End(short.orders), screen.state)
                        if (!lateComesFirst) {
                            screen.reply(old, late)
                            assertEquals(End(short.orders), screen.state)
                        }
                    }
                }
            }
        }

    @Test
    fun `F-44 a late page is ignored while the next page of the new list loads`() =
        runTest {
            val screen = Screen(this)
            screen.loadSecond()
            screen.act { startOver() }
            screen.reply(2, first)
            screen.act { rowsLeftBelow(10) }

            screen.reply(1, null)
            assertEquals(LoadingMore(first.orders), screen.state)

            screen.reply(3, second)
            assertEquals(Ready(first.orders + second.orders), screen.state)
        }

    @Test
    fun `F-71 another filter clears the rows and loads its first page`() =
        runTest {
            for (filter in listOf(Buys, Sells, NotFilled)) {
                inEveryState { state ->
                    val before = asked.size
                    act { choose(filter) }

                    assertEquals(Loading, this.state)
                    assertEquals(filter, history.filter.value)
                    assertEquals(before + 1, asked.size, "$state")
                    assertEquals(filter to null, asked.last())
                }
            }
        }

    @Test
    fun `F-70 the next page has the same filter`() =
        runTest {
            val screen = Screen(this)
            screen.openFirst()
            screen.act { choose(Buys) }
            screen.reply(1, first)

            screen.act { rowsLeftBelow(10) }

            assertEquals(Buys to 151L, screen.asked.last())
        }

    @Test
    fun `F-71 a late page of the old filter is ignored`() =
        runTest {
            val screen = Screen(this)
            screen.loadSecond()
            screen.act { choose(Sells) }

            screen.reply(1, second)
            assertEquals(Loading, screen.state)

            screen.reply(2, short)
            assertEquals(End(short.orders), screen.state)
        }

    @Test
    fun `F-71 a late page is ignored when the same filter is chosen again`() =
        runTest {
            val screen = Screen(this)
            screen.act { open() }
            screen.act { choose(Sells) }
            screen.act { choose(All) }

            screen.reply(0, first)
            assertEquals(Loading, screen.state)

            screen.reply(2, short)
            assertEquals(End(short.orders), screen.state)
        }

    @Test
    fun `F-71 a new order is added only if it matches the filter`() =
        runTest {
            // Source: F-70. A side counts filled and not filled orders.
            val orders =
                mapOf(
                    savedOrder(201, Side.Buy) to setOf(All, Buys),
                    savedOrder(201, Side.Sell) to setOf(All, Sells),
                    savedOrder(201, Side.Buy, isFilled = false) to setOf(All, Buys, NotFilled),
                    savedOrder(201, Side.Sell, isFilled = false) to setOf(All, Sells, NotFilled),
                )
            for ((order, filters) in orders) {
                for (filter in OrderFilter.entries) {
                    val screen = Screen(this)
                    screen.openFirst()
                    if (filter != All) {
                        screen.act { choose(filter) }
                        screen.reply(1, first)
                    }

                    screen.act { orderSaved(order) }

                    val new = if (filter in filters) listOf(order) else emptyList()
                    assertEquals(Ready(new + first.orders), screen.state, "$filter")
                }
            }
        }

    @Test
    fun `SM-7 an order that does not match is not an event in any state`() =
        runTest {
            val buy = savedOrder(201, Side.Buy)
            val replies =
                mapOf(
                    emptyPage(hasAnyOrder = true) to Empty(hasAnyOrder = true),
                    short to End(short.orders),
                    null to Failed,
                )
            for ((reply, state) in replies) {
                val screen = Screen(this)
                screen.openFirst()
                screen.act { choose(Sells) }
                screen.act { orderSaved(buy) }
                assertEquals(Loading, screen.state)
                screen.reply(1, reply)
                assertEquals(state, screen.state)

                screen.act { orderSaved(buy) }

                assertEquals(state, screen.state)
                assertEquals(2, screen.asked.size)
            }

            val screen = Screen(this)
            screen.openFirst()
            screen.act { choose(Sells) }
            screen.reply(1, first)
            screen.act { rowsLeftBelow(10) }
            screen.act { orderSaved(buy) }
            assertEquals(LoadingMore(first.orders), screen.state)
            screen.reply(2, null)
            screen.act { orderSaved(buy) }
            assertEquals(MoreFailed(first.orders), screen.state)
            assertEquals(3, screen.asked.size)
        }
}
