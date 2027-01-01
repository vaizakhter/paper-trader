package io.github.vaizakhter.papertrader.storage

import io.github.vaizakhter.papertrader.money.Side
import kotlinx.coroutines.test.runTest
import java.sql.SQLException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val ORDERS = 100_000
private const val PAIRS = 31_666

// The first order of a pair, which is filled.
private const val MIDDLE = 3 * (PAIRS / 2)
private const val ROWS_FOR_EACH_MEASURE = 10_000
private const val MOST_GROWTH = 500_000L

/** Source: F-45. */
internal class CheckEveryOrderTest : OrdersTest() {
    @Test
    fun `F-45 a wrong first, middle or last of 100000 orders is found`() =
        runTest {
            val right = phoneWithManyOrders()
            assertEquals(OpenResult.Ready, testLedger(right).open())

            for (wrong in listOf(0, MIDDLE, ORDERS - 1)) {
                val phone = phoneWithManyOrders(wrong)
                assertEquals(OpenResult.DoesNotMatch, testLedger(phone).open(), "Order $wrong")
            }
        }

    @Test
    fun `F-45 the check does not hold 100000 orders in memory`() =
        runTest {
            val phone = phoneWithManyOrders()
            val files = RowFiles(phone)
            var rows = 0
            val used = mutableListOf<Long>()
            files.beforeEachRow = { if (++rows % ROWS_FOR_EACH_MEASURE == 0) used += usedMemory() }

            assertEquals(OpenResult.Ready, SqlLedger(files, phone.clock, phone.dispatcher).open())

            assertTrue(used.size >= 2 * PAIRS / ROWS_FOR_EACH_MEASURE, "Only $rows rows were read")
            val growth = used.max() - used.first()
            assertTrue(growth < MOST_GROWTH, "$growth bytes more after $rows rows: $used")
        }

    @Test
    fun `X-12 a read that fails after many orders gives CannotOpen`() =
        runTest {
            val phone = phoneWithManyOrders()
            val files = RowFiles(phone)
            var rows = 0
            files.beforeEachRow = {
                if (++rows == PAIRS) throw SQLException("The disk fails in this test")
            }
            val ledger = SqlLedger(files, phone.clock, phone.dispatcher)

            assertEquals(OpenResult.CannotOpen, ledger.open())

            assertEquals(null, ledger.wallet.value)
        }

    // $500 buys 0.00978951 BTC, which sells for $499.99 (F-15). So each pair costs 1 cent.
    private suspend fun phoneWithManyOrders(wrong: Int? = null): TestPhone {
        val phone = openTrader().phone
        phone.closeApp()
        val buy = filledRow(Side.Buy, phone, usd = 50_000)
        val sell = filledRow(Side.Sell, phone, usd = 49_999)
        val refused = refusedRow(buy(usd(499)), "under_minimum", phone.time)
        val rows =
            sequence {
                repeat(PAIRS) { pair ->
                    val before = 1_000_000L - pair
                    yield(buy.copy(usdAfter = before - 50_000, btcAfter = 978_951))
                    yield(refused)
                    // A page without any filled order must not end the check.
                    if (pair == PAIRS / 2) repeat(ORDERS - 3 * PAIRS) { yield(refused) }
                    yield(sell.copy(usdAfter = before - 1, btcAfter = 0))
                }
            }
        val numbered =
            rows.mapIndexed { index, row ->
                val usdAfter = if (index == wrong) row.usdAfter?.plus(1) else row.usdAfter
                row.copy(id = "order-$index", usdAfter = usdAfter)
            }
        saveRows(phone.database, numbered, usd = 1_000_000L - PAIRS, btc = 0)
        val saved =
            withDatabase(phone.database) {
                it.executeQuery("SELECT count(*) FROM orders").getInt(1)
            }
        assertEquals(ORDERS, saved)
        return phone
    }

    private fun filledRow(
        side: Side,
        phone: TestPhone,
        usd: Long,
    ): OrderRow =
        refusedRow(order(side, btc(978_951)), "", phone.time).copy(
            status = "filled",
            reason = null,
            usd = usd,
            btc = 978_951,
            price = price.cents,
        )

    private fun usedMemory(): Long {
        System.gc()
        return Runtime.getRuntime().run { totalMemory() - freeMemory() }
    }
}
