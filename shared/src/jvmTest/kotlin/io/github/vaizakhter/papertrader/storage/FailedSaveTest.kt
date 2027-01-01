package io.github.vaizakhter.papertrader.storage

import kotlinx.coroutines.test.runTest
import java.sql.DriverManager
import java.sql.SQLException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/** MT-7. A wrong setting (F-39) already fails the opening, in OpenDatabaseTest. */
internal class FailedSaveTest : OrdersTest() {
    private val saveFailed = SaveResult.NotFilled(Reason.SaveFailed)
    private val order = buy(usd(50_000))
    private val tooExpensive = buy(btc(20_000_000))

    @Test
    fun `F-21 an error at any step of a save leaves nothing of the trade`() =
        runTest {
            val steps = stepsOf(order)
            for (failing in 0 until steps.indexOfFirst { it.isSaved }) {
                val case = "$failing: ${steps[failing]}"
                val trader = traderWithOneTrade()
                val rows = trader.rows
                val wallet = trader.ledger.wallet.value
                trader.failWhen { index, _ -> index == failing }

                assertEquals(saveFailed, trader.ledger.save(order, price), case)

                trader.assertWallet(wallet, case)
                val refused = refusedRow(order, "save_failed", trader.phone.time)
                assertEquals(rows + refused, trader.rows, case)
                trader.fill(buy(usd(50_000)), price)
                trader.assertWallet(replay(trader.rows), case)
                trader.phone.closeApp()
            }
        }

    @Test
    fun `X-11 a save that reports an error but is in the database counts as filled`() =
        runTest {
            val trader = traderWithOneTrade()
            var failed = false
            trader.failWhen { _, step -> (!failed && step.isSaved).also { failed = failed || it } }

            val filled = trader.fill(order, price)

            assertTrue(failed)
            assertEquals(filled.order, trader.ledger.find(order.id))
            assertEquals(listOf("filled", "filled"), trader.rows.map { it.status })
            trader.assertWallet(replay(trader.rows))
        }

    @Test
    fun `F-65 a database that is gone from any step on gives Unknown and no wrong order`() =
        runTest {
            val steps = stepsOf(order)
            val saved = steps.indexOfFirst { it.isSaved }
            for (failing in 0..saved) {
                val case = "$failing: ${steps[failing]}"
                val trader = traderWithOneTrade()
                val wallet = trader.ledger.wallet.value
                trader.failWhen { index, _ -> index >= failing }

                assertEquals(SaveResult.Unknown, trader.ledger.save(order, price), case)

                assertEquals(wallet, trader.ledger.wallet.value, case)

                trader.phone.closeApp()
                val reopened = openTrader(trader.phone)
                val expected =
                    if (failing ==
                        saved
                    ) {
                        listOf("filled", "filled")
                    } else {
                        listOf("filled")
                    }
                assertEquals(expected, reopened.rows.map { it.status }, case)
                reopened.assertWallet(replay(reopened.rows), case)
                trader.phone.closeApp()
            }
        }

    @Test
    fun `F-65 an unknown result is never saved as not filled`() =
        runTest {
            val trader = traderWithOneTrade()
            val rows = trader.rows
            val wallet = trader.ledger.wallet.value
            var failed = false
            trader.failWhen { _, step ->
                val fails = if (failed) step.isRead else step.sql == Step.COMMIT
                failed = failed || fails
                fails
            }

            assertEquals(SaveResult.Unknown, trader.ledger.save(order, price))

            trader.assertWallet(wallet)
            assertEquals(rows, trader.rows)
        }

    @Test
    fun `F-66 a repeated key after an unknown result brings the new balances`() =
        runTest {
            val saved = stepsOf(order).indexOfFirst { it.isSaved }
            val trader = traderWithOneTrade()
            trader.failWhen { index, _ -> index >= saved }
            assertEquals(SaveResult.Unknown, trader.ledger.save(order, price))
            trader.failWhen { _, _ -> false }
            trader.phone.time += 1.seconds

            trader.fill(order, price)

            assertEquals(2, trader.rows.size)
            trader.assertWallet(replay(trader.rows))
        }

    @Test
    fun `F-65 the result is as usual when no order can be written`() =
        runTest {
            for ((refused, result) in listOf(
                order to saveFailed,
                tooExpensive to SaveResult.NotFilled(Reason.PriceMoved),
            )) {
                val trader = traderWithOneTrade()
                val rows = trader.rows
                val wallet = trader.ledger.wallet.value
                trader.failWhen { _, step -> step.isInsert }

                assertEquals(result, trader.ledger.save(refused, price))

                trader.assertWallet(wallet)
                assertEquals(rows, trader.rows)
                trader.phone.closeApp()
            }
        }

    @Test
    fun `F-65 the save of an order that is not filled is not tried again`() =
        runTest {
            val steps = stepsOf(tooExpensive)
            val insert = steps.indexOfFirst { it.isInsert }
            val saved = insert + steps.drop(insert).indexOfFirst { it.isSaved }
            for (failing in insert..saved) {
                val case = "$failing: ${steps[failing]}"
                val trader = traderWithOneTrade()
                val rows = trader.rows
                val wallet = trader.ledger.wallet.value
                trader.failWhen { index, _ -> index == failing }

                val result = trader.ledger.save(tooExpensive, price)

                assertEquals(SaveResult.NotFilled(Reason.PriceMoved), result, case)
                trader.assertWallet(wallet, case)
                val refused = refusedRow(tooExpensive, "price_moved", trader.phone.time)
                val expected = if (failing == saved) rows + refused else rows
                assertEquals(expected, trader.rows, case)
                trader.phone.closeApp()
            }
        }

    @Test
    fun `M-6 a locked database changes nothing, and the next order fills after it`() =
        runTest {
            val trader = traderWithOneTrade()
            val rows = trader.rows
            val wallet = trader.ledger.wallet.value

            val url = "jdbc:sqlite:${trader.phone.database.path}"
            DriverManager.getConnection(url).use { other ->
                other.createStatement().use { it.execute("BEGIN IMMEDIATE") }
                assertEquals(saveFailed, trader.ledger.save(order, price))
            }

            trader.assertWallet(wallet)
            assertEquals(rows, trader.rows)
            trader.fill(buy(usd(50_000)), price)
            trader.assertWallet(replay(trader.rows))
        }

    @Test
    fun `X-10 a full disk changes nothing, and orders fill again when there is room`() =
        runTest {
            val trader = traderWithOneTrade()
            limitPages(
                trader,
                trader.phone.drivers
                    .last()
                    .setting("page_count")
                    .toLong(),
            )
            val results =
                generateSequence { buy(usd(500)) }
                    .take(500)
                    .iterator()
            var result: SaveResult = trader.fill(results.next(), price)
            var wallet = trader.ledger.wallet.value

            while (result is SaveResult.Filled && results.hasNext()) {
                wallet = trader.ledger.wallet.value
                result = trader.ledger.save(results.next(), price)
            }

            assertEquals(saveFailed, result)
            trader.assertWallet(wallet)
            assertEquals(wallet, replay(trader.rows))
            limitPages(trader, 1_000_000)
            trader.fill(order, price)
            trader.assertWallet(replay(trader.rows))
            assertNotEquals(wallet, trader.ledger.wallet.value)
        }

    private suspend fun traderWithOneTrade(): Trader =
        openTrader().also { it.fill(buy(usd(100_000)), price) }

    private suspend fun stepsOf(order: OrderRequest): List<Step> {
        val trader = traderWithOneTrade()
        val steps = mutableListOf<Step>()
        trader.files.onStep = { steps += it }
        trader.ledger.save(order, price)
        trader.phone.closeApp()
        return steps
    }

    private fun Trader.failWhen(fails: (Int, Step) -> Boolean) {
        var index = 0
        files.onStep = {
            if (fails(index++, it)) throw SQLException("The disk fails in this test")
        }
    }

    // SQLite answers this setting with a row, so it is not run with `execute`.
    private fun limitPages(
        trader: Trader,
        pages: Long,
    ) {
        trader.phone.drivers
            .last()
            .setting("max_page_count = $pages")
    }
}
