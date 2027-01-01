package io.github.vaizakhter.papertrader.storage

import kotlinx.coroutines.test.runTest
import java.sql.SQLException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** MT-5. */
internal class KilledAtEveryStepTest : OrdersTest() {
    @Test
    fun `M-8 the app killed at any step of a trade has all of it or nothing`() =
        runTest { assertAllOrNothing(buy(usd(50_000)), "filled") }

    @Test
    fun `X-9 the app killed at any step of a refused order has all of it or nothing`() =
        runTest { assertAllOrNothing(buy(btc(20_000_000)), "not_filled") }

    @Test
    fun `X-9 the app killed at any step of a failed save has all of its result or nothing`() =
        runTest {
            var failed = false
            assertAllOrNothing(buy(usd(50_000)), "not_filled") { step ->
                if (!failed && step.sql == Step.COMMIT) {
                    failed = true
                    throw SQLException("The disk fails in this test")
                }
            }
        }

    private suspend fun assertAllOrNothing(
        order: OrderRequest,
        status: String,
        alsoAtStep: (Step) -> Unit = {},
    ) {
        val trader = openTrader()
        trader.fill(buy(usd(100_000)), price)
        val before = trader.rows
        val killed = mutableListOf<Pair<Step, TestPhone>>()
        trader.files.onStep = { step ->
            killed += step to trader.phone.killedNow()
            alsoAtStep(step)
        }

        trader.ledger.save(order, price)

        val after = trader.rows
        assertEquals(listOf("filled", status), after.map { it.status })
        val insert = killed.indexOfLast { (step, _) -> step.isInsert }
        val saved = insert + killed.drop(insert).indexOfFirst { (step, _) -> step.isSaved }
        assertTrue(saved > insert)
        killed.forEachIndexed { index, (step, phone) ->
            val case = "Killed at $index: $step"
            val reopened = openTrader(phone)
            val rows = if (index < saved) before else after
            assertEquals(rows, reopened.rows, case)
            reopened.assertWallet(replay(rows), case)
            phone.closeApp()
        }
        val afterReceipt = openTrader(trader.phone.killedNow())
        assertEquals(after, afterReceipt.rows)
        afterReceipt.assertWallet(replay(after))
    }
}
