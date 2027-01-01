package io.github.vaizakhter.papertrader.storage

import kotlinx.coroutines.test.runTest
import java.sql.SQLException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

internal class UnreadableOrdersTest : OrdersTest() {
    // The same key may be in the database, and nothing can look (F-66).
    @Test
    fun `X-11 a save while the database is not open gives Unknown`() =
        runTest {
            val phone = newPhone()

            val result = testLedger(phone).save(buy(usd(50_000)), price)

            assertEquals(SaveResult.Unknown, result)
            assertEquals(emptyList(), phone.databaseFiles())
        }

    // "Not found" becomes "nothing was traded" on the screen (SM-5).
    @Test
    fun `X-11 a key that cannot be looked up is never reported as not found`() =
        runTest {
            val trader = openTrader()
            val order = buy(usd(50_000))
            trader.fill(order, price)
            trader.files.onStep = { throw SQLException("The disk fails in this test") }

            assertFails { trader.ledger.find(order.id) }
            assertFails { testLedger(newPhone()).find(order.id) }
        }
}
