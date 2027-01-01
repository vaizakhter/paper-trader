package io.github.vaizakhter.papertrader.storage

import kotlinx.coroutines.test.runTest
import java.sql.SQLException
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

internal class OrderRulesInDatabaseTest : OrdersTest() {
    private val filled =
        mapOf(
            "number" to "1000",
            "id" to "'first'",
            "status" to "'filled'",
            "reason" to "NULL",
            "side" to "'buy'",
            "asked_unit" to "'usd'",
            "asked" to "50000",
            "usd" to "50000",
            "btc" to "978951",
            "price" to "5107505",
            "at" to "1798727528000",
            "usd_after" to "950000",
            "btc_after" to "978951",
        )
    private val notFilled =
        filled + listOf("usd", "btc", "price", "usd_after", "btc_after").associateWith { "NULL" } +
            mapOf("status" to "'not_filled'", "reason" to "'price_moved'")

    @Test
    fun `F-29 the database refuses a filled order with an empty or zero amount`() =
        runTest {
            val phone = openTrader().phone

            for (column in listOf("asked", "usd", "btc")) {
                for (amount in listOf("NULL", "0", "-1")) {
                    assertRefused(phone, filled + (column to amount))
                }
            }
            insert(phone, filled + mapOf("asked" to "1", "usd" to "1", "btc" to "1"))
        }

    @Test
    fun `F-29 the database refuses an order that is not filled with a price or a balance`() =
        runTest {
            val phone = openTrader().phone

            for (column in listOf("price", "usd_after", "btc_after")) {
                assertRefused(phone, notFilled + (column to "1"))
            }
            insert(phone, notFilled)
        }

    @Test
    fun `F-69 the database refuses a second row with the same key, and an empty key`() =
        runTest {
            val phone = openTrader().phone
            insert(phone, filled)

            val another = filled + ("number" to "1001")
            assertRefused(phone, another)
            assertRefused(phone, notFilled + ("number" to "1001"))
            assertRefused(phone, another + ("id" to "NULL"))
            assertRefused(phone, another + ("id" to "''"))
            insert(phone, another + ("id" to "'second'"))
        }

    private fun insert(
        phone: TestPhone,
        row: Map<String, String>,
    ) {
        val columns = row.keys.joinToString()
        val values = row.values.joinToString()
        withDatabase(phone.database) {
            assertEquals(1, it.executeUpdate("INSERT INTO orders ($columns) VALUES ($values)"))
        }
    }

    private fun assertRefused(
        phone: TestPhone,
        row: Map<String, String>,
    ) {
        val rows = orderRows(phone.database)
        val error = assertFailsWith<SQLException>("$row") { insert(phone, row) }
        assertContains(error.message.orEmpty(), "constraint", ignoreCase = true)
        assertEquals(rows, orderRows(phone.database))
    }
}
