package io.github.vaizakhter.papertrader.storage

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.measureTimedValue

private const val ORDERS = 100_000
private const val PAGE = 50

/** Source: N-11. */
internal class HistorySpeedTest : OrdersTest() {
    // The sells and the not filled orders are the oldest, so finding the newest of them has to
    // pass almost every order.
    @Test
    fun `N-11 the first and the last page of 100000 orders each take under 100 ms`() =
        runTest {
            val phone = newPhone()
            val old = List(120) { if (it % 2 == 0) OrderKind.FilledSell else OrderKind.RefusedBuy }
            val buys = List(ORDERS - old.size - 1) { OrderKind.FilledBuy }
            saveOrders(phone, listOf(OrderKind.FilledBuy) + old + buys)
            val ledger = SqlLedger(TestFiles(phone), phone.clock, phone.dispatcher)
            assertEquals(OpenResult.Ready, ledger.open())

            for (filter in OrderFilter.entries) {
                val orders = ordersOf(phone.database, filter)
                val lastPage = (orders.size - 1) / PAGE * PAGE
                val pages =
                    mapOf(
                        "first" to (null to orders.take(PAGE)),
                        "last" to (orders[lastPage - 1].number to orders.drop(lastPage)),
                    )
                for ((name, page) in pages) {
                    val (before, expected) = page
                    val times =
                        List(3) {
                            val (read, time) = measureTimedValue { ledger.page(filter, before) }
                            assertEquals(expected, read?.orders, "$filter, $name page")
                            time
                        }
                    println("N-11 $filter, $name page of $ORDERS orders: $times")
                    assertTrue(times.max() < 100.milliseconds, "$filter, $name: $times")
                }
            }
        }
}
