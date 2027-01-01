package io.github.vaizakhter.papertrader.storage

import kotlinx.coroutines.test.runTest
import java.sql.SQLException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

internal class CheckCutOffTest : OrdersTest() {
    @Test
    fun `X-12 a disk that fails at any step or row of the check gives CannotOpen`() =
        runTest {
            val trader = openTrader()
            trade(trader)
            val phone = trader.phone
            phone.closeApp()
            val cells = readCells(phone.database)
            val files = RowFiles(phone)
            var index = 0
            var rows = 0
            var failsAt = Int.MAX_VALUE
            val next = { if (index++ == failsAt) throw SQLException("The disk fails in this test") }
            phone.beforeEachStep = next
            files.beforeEachRow = {
                rows++
                next()
            }
            val ledger = SqlLedger(files, phone.clock, phone.dispatcher)
            assertEquals(OpenResult.Ready, ledger.open())
            assertTrue(rows > FILLED_ORDERS, "Only $rows rows were read")

            for (step in 0 until index) {
                index = 0
                failsAt = step
                assertEquals(OpenResult.CannotOpen, ledger.open(), "Step $step")
                assertEquals(null, ledger.wallet.value, "Step $step")
                assertEquals(cells, readCells(phone.database), "Step $step")

                failsAt = Int.MAX_VALUE
                assertEquals(OpenResult.Ready, ledger.open(), "After step $step")
                assertEquals(tradedWallet(phone), ledger.wallet.value, "After step $step")
            }
        }
}
