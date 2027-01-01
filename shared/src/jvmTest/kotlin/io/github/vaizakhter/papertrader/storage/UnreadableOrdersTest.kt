package io.github.vaizakhter.papertrader.storage

import kotlinx.coroutines.test.runTest
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.sql.SQLException
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse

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

    @Test
    fun `F-68 a saved key with another amount is logged without the amounts or the key`() =
        runTest {
            val trader = openTrader()
            val order = buy(usd(50_000))
            trader.fill(order, price)
            val log = ByteArrayOutputStream()
            val usual = System.out
            System.setOut(PrintStream(log, true))

            try {
                trader.ledger.save(order, price)
                assertFalse("F-68" in log.toString())
                trader.ledger.save(order.copy(amount = usd(60_000)), price)
            } finally {
                System.setOut(usual)
            }

            assertContains(log.toString(), "F-68")
            assertFalse(order.id in log.toString() || "60000" in log.toString())
        }
}
