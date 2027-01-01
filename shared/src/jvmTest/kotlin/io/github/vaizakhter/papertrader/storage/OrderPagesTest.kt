package io.github.vaizakhter.papertrader.storage

import io.github.vaizakhter.papertrader.storage.OrderFilter.All
import io.github.vaizakhter.papertrader.storage.OrderFilter.Buys
import io.github.vaizakhter.papertrader.storage.OrderFilter.NotFilled
import io.github.vaizakhter.papertrader.storage.OrderFilter.Sells
import io.github.vaizakhter.papertrader.storage.OrderKind.FilledBuy
import io.github.vaizakhter.papertrader.storage.OrderKind.FilledSell
import io.github.vaizakhter.papertrader.storage.OrderKind.RefusedBuy
import io.github.vaizakhter.papertrader.storage.OrderKind.RefusedSell
import kotlinx.coroutines.test.runTest
import java.sql.SQLException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Expected orders: read from the same file with plain SQL (M-11). */
internal class OrderPagesTest : OrdersTest() {
    private suspend fun phoneWith(kinds: List<OrderKind>): TestPhone =
        newPhone().also { saveOrders(it, kinds) }

    private suspend fun openPages(
        phone: TestPhone,
        files: DatabaseFiles = TestFiles(phone),
    ): SqlLedger =
        SqlLedger(files, phone.clock, phone.dispatcher)
            .also { assertEquals(OpenResult.Ready, it.open()) }

    private suspend fun OrderPages.everyPage(filter: OrderFilter): List<OrderPage> {
        val pages = mutableListOf(assertNotNull(page(filter, before = null)))
        while (pages.last().hasMore) {
            check(pages.size < 20) { "The pages do not end" }
            val last =
                pages
                    .last()
                    .orders
                    .last()
                    .number
            pages += assertNotNull(page(filter, before = last))
        }
        return pages
    }

    @Test
    fun `F-40 the number of orders decides the pages, for every filter`() =
        runTest {
            // By hand: pages of 50, and no empty page after a full one.
            val sizes =
                mapOf(
                    0 to listOf(0),
                    1 to listOf(1),
                    49 to listOf(49),
                    50 to listOf(50),
                    51 to listOf(50, 1),
                    100 to listOf(50, 50),
                    101 to listOf(50, 50, 1),
                )
            // For each filter, orders that match and orders between them that do not.
            val kinds =
                mapOf(
                    All to (listOf(FilledBuy, RefusedSell) to emptyList()),
                    Buys to (listOf(FilledBuy, RefusedBuy) to listOf(RefusedSell)),
                    Sells to (listOf(RefusedSell) to listOf(FilledBuy)),
                    NotFilled to (listOf(RefusedBuy, RefusedSell) to listOf(FilledBuy)),
                )
            for ((filter, both) in kinds) {
                val (matching, others) = both
                for ((count, expected) in sizes) {
                    val case = "$count orders, $filter"
                    val saved = List(count) { others + matching[it % matching.size] }.flatten()
                    val phone = phoneWith(saved + others)

                    val pages = openPages(phone).everyPage(filter)

                    assertEquals(expected, pages.map { it.orders.size }, case)
                    assertEquals(
                        ordersOf(phone.database, filter),
                        pages.flatMap { it.orders },
                        case,
                    )
                    phone.closeApp()
                }
            }
        }

    @Test
    fun `M-11 every filter shows its orders with every saved value, newest first`() =
        runTest {
            // 20 orders, so each of the 5 reasons and both units are there.
            val round = listOf(FilledBuy, FilledSell, RefusedBuy, RefusedSell)
            val phone = phoneWith(List(5) { round }.flatten())
            val pages = openPages(phone)
            // Source: F-70. By hand from the order of `round`, which starts with number 1.
            val matching =
                mapOf(
                    All to setOf(1, 2, 3, 0),
                    Buys to setOf(1, 3),
                    Sells to setOf(2, 0),
                    NotFilled to setOf(3, 0),
                )

            for ((filter, rests) in matching) {
                val page = assertNotNull(pages.page(filter, before = null))

                val numbers = (20L downTo 1).filter { (it % 4).toInt() in rests }
                assertEquals(numbers, page.orders.map { it.number }, "$filter")
                assertEquals(ordersOf(phone.database, filter), page.orders, "$filter")
            }
        }

    @Test
    fun `B-9 three trades made by the app show newest first`() =
        runTest {
            val phone = newPhone()
            val ledger = openPages(phone)
            val sent = listOf(buy(usd(50_000)), sell(btc(500_000)), buy(usd(1_000)))
            sent.forEach { ledger.save(it, price) }

            val page = ledger.page(All, before = null)

            val expected = sent.reversed().map { assertNotNull(ledger.find(it.id)) }
            assertEquals(OrderPage(expected, hasMore = false, hasAnyOrder = true), page)
        }

    @Test
    fun `F-70 the only sell is order 3 of 500`() =
        runTest {
            val phone = phoneWith(List(500) { if (it == 2) FilledSell else FilledBuy })

            val page = assertNotNull(openPages(phone).page(Sells, before = null))

            assertEquals(listOf(3L), page.orders.map { it.number })
            assertFalse(page.hasMore)
        }

    @Test
    fun `F-33 a page has only orders below the given number`() =
        runTest {
            val pages = openPages(phoneWith(List(101) { FilledBuy }))
            val expected =
                mapOf(
                    null to (101L downTo 52),
                    1_000L to (101L downTo 52),
                    101L to (100L downTo 51),
                    52L to (51L downTo 2),
                    51L to (50L downTo 1),
                    2L to (1L downTo 1),
                    1L to LongRange.EMPTY,
                )
            for ((before, numbers) in expected) {
                val page = assertNotNull(pages.page(All, before))

                assertEquals(numbers.toList(), page.orders.map { it.number }, "Before $before")
                assertEquals(before !in setOf(51L, 2L, 1L), page.hasMore, "Before $before")
                assertTrue(page.hasAnyOrder, "Before $before")
            }
        }

    @Test
    fun `F-33 new orders between two pages repeat nothing and hide nothing`() =
        runTest {
            for (filter in OrderFilter.entries) {
                val phone = phoneWith(List(240) { OrderKind.entries[it % 4] })
                val ledger = openPages(phone)
                val before = ordersOf(phone.database, filter)
                val first = assertNotNull(ledger.page(filter, before = null)).orders

                ledger.save(buy(usd(499)), price)
                ledger.save(sell(usd(499)), price)
                val second = assertNotNull(ledger.page(filter, first.last().number)).orders

                assertEquals(before.take(100), first + second, "$filter")
                val newest = ledger.everyPage(filter).flatMap { it.orders }
                assertEquals(ordersOf(phone.database, filter), newest, "$filter")
                phone.closeApp()
            }
        }

    @Test
    fun `SM-7 hasAnyOrder ignores the filter`() =
        runTest {
            val none = OrderPage(emptyList(), hasMore = false, hasAnyOrder = false)
            val noMatch = none.copy(hasAnyOrder = true)
            val empty = openPages(newPhone())
            val onlyBuys = openPages(phoneWith(listOf(FilledBuy, FilledBuy)))
            val onlyRefusedSells = openPages(phoneWith(listOf(RefusedSell)))

            for (filter in OrderFilter.entries) {
                assertEquals(none, empty.page(filter, before = null), "$filter")
            }
            assertEquals(noMatch, onlyBuys.page(Sells, before = null))
            assertEquals(noMatch, onlyBuys.page(NotFilled, before = null))
            assertEquals(noMatch, onlyRefusedSells.page(Buys, before = null))
        }

    @Test
    fun `SM-7 a page is null while the database is not open`() =
        runTest {
            val closed = newPhone()
            val damaged = damagedPhone()
            val cannotOpen = SqlLedger(TestFiles(damaged), damaged.clock, damaged.dispatcher)
            assertEquals(OpenResult.CannotOpen, cannotOpen.open())

            for (filter in OrderFilter.entries) {
                val ledger = SqlLedger(TestFiles(closed), closed.clock, closed.dispatcher)
                assertEquals(null, ledger.page(filter, before = null), "$filter")
                assertEquals(null, cannotOpen.page(filter, before = null), "$filter")
            }
            assertEquals(emptyList(), closed.databaseFiles())
        }

    @Test
    fun `SM-7 a page is null when any of its reads fails, and can be read later`() =
        runTest {
            val phone = phoneWith(List(60) { FilledBuy })
            val files = OrderFiles(phone)
            val ledger = openPages(phone, files)
            val wallet = ledger.wallet.value
            for (before in listOf(null, 11L)) {
                var reads = 0
                files.onStep = { if (it.isRead && !it.done) reads++ }
                val page = assertNotNull(ledger.page(All, before))
                assertTrue(reads > 0)

                for (failing in 0 until reads) {
                    var read = 0
                    files.onStep = {
                        if (it.isRead && !it.done && read++ == failing) {
                            throw SQLException("The disk fails in this test")
                        }
                    }
                    assertEquals(null, ledger.page(All, before), "Read $failing")
                    assertEquals(wallet, ledger.wallet.value)
                }

                files.onStep = {}
                assertEquals(page, ledger.page(All, before))
            }
            assertEquals(wallet, savedWallet(phone.database))
        }

    @Test
    fun `SM-7 a page is null when the disk fails halfway through its rows`() =
        runTest {
            val phone = phoneWith(List(60) { FilledBuy })
            val files = RowFiles(phone)
            val ledger = openPages(phone, files)
            val wallet = ledger.wallet.value
            var rows = 0
            files.beforeEachRow = {
                if (++rows == 30) throw SQLException("The disk fails in this test")
            }

            assertEquals(null, ledger.page(All, before = null))

            assertEquals(wallet, ledger.wallet.value)
        }

    // The database accepts any text as a reason, so this row opens and cannot be shown.
    @Test
    fun `SM-7 a page is null when one of its orders cannot be read`() =
        runTest {
            val phone = phoneWith(listOf(FilledBuy))
            val wallet = savedWallet(phone.database)
            val unknown = refusedRow(buy(usd(499)), "unknown", phone.time)
            saveRows(
                phone.database,
                sequenceOf(unknown),
                wallet.usd.value,
                wallet.btc.value,
            )
            val ledger = openPages(phone)

            assertEquals(null, ledger.page(All, before = null))

            assertEquals(wallet, ledger.wallet.value)
        }

    @Test
    fun `F-37 a page is not read on the thread of the caller`() =
        runTest {
            val phone = phoneWith(listOf(FilledBuy))
            val ledger = openPages(phone)
            phone.threads.clear()

            assertNotNull(ledger.page(All, before = null))

            assertTrue(phone.threads.isNotEmpty())
            assertFalse(Thread.currentThread() in phone.threads)
        }
}
