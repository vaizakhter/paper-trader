package io.github.vaizakhter.papertrader.storage

import kotlinx.coroutines.test.runTest
import java.sql.SQLException
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Source: "Fields of a saved order". */
internal class OrderRowChecksTest : OrdersTest() {
    private val amounts = listOf("usd", "btc", "price", "usd_after", "btc_after")

    @Test
    fun `F-29 the database refuses a copy of a saved order that breaks a rule`() =
        runTest {
            val trader = openTrader()
            val filled = buy(usd(50_000))
            val refused = buy(usd(499))
            trader.fill(filled, price)
            trader.ledger.save(refused, price)
            val rows = trader.rows

            val broken =
                amounts.map { Triple(filled, it, "NULL") } +
                    amounts.map { Triple(filled, it, "-1") } +
                    amounts.map { Triple(refused, it, "1") } +
                    listOf(
                        Triple(filled, "price", "0"),
                        Triple(filled, "status", "'not_filled'"),
                        Triple(filled, "status", "'running'"),
                        Triple(filled, "reason", "'price_moved'"),
                        Triple(filled, "side", "'hold'"),
                        Triple(filled, "asked_unit", "'eur'"),
                        Triple(filled, "at", "NULL"),
                        Triple(refused, "status", "'filled'"),
                        Triple(refused, "reason", "NULL"),
                    )
            for ((order, column, value) in broken) {
                val error =
                    assertFailsWith<SQLException>("$column = $value") {
                        copy(trader, order, mapOf("id" to "'copy'", column to value))
                    }
                assertContains(error.message.orEmpty(), "constraint", ignoreCase = true)
            }

            assertEquals(rows, trader.rows)
            copy(trader, filled, mapOf("id" to "'copy'"))
            copy(trader, refused, mapOf("id" to "'another copy'"))
        }

    private fun copy(
        trader: Trader,
        order: OrderRequest,
        changes: Map<String, String>,
    ) {
        val values = ORDER_COLUMNS.split(", ").joinToString { changes[it] ?: it }
        withDatabase(trader.phone.database) {
            it.executeUpdate(
                "INSERT INTO orders ($ORDER_COLUMNS) " +
                    "SELECT $values FROM orders WHERE id = '${order.id}'",
            )
        }
    }
}
