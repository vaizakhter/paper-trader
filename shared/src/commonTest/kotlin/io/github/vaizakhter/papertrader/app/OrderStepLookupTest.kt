package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.money.Side
import io.github.vaizakhter.papertrader.storage.OpenResult
import io.github.vaizakhter.papertrader.storage.Outcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class OrderStepLookupTest {
    // X-11: the save reported an unclear result, and the row is in the database.
    @Test
    fun `3-1a X-11 checkNow opens the database and finds the saved order`() =
        orderTest {
            ledger.saveMode = { SaveMode.UnknownSaved }
            openConfirm(Side.Buy, "500")

            confirm()

            val unknown = isFailed()
            assertEquals(OrderProblem.NotSure, unknown.problem)
            assertNull(unknown.balances)
            assertEquals(Portfolio.Failed(DataProblem.CannotOpen), portfolio)
            assertEquals(emptyList(), ledger.findIds)
            assertEquals(1, ledger.openCalls)

            act { checkNow() }

            val filled = isFilled()
            assertEquals("+0.00978951 BTC", filled.quantity)
            assertEquals("-$500.00", filled.total)
            assertEquals("$51,075.05", filled.price)
            assertEquals("$9,500.00", filled.usd)
            assertEquals("0.00978951 BTC", filled.btc)
            assertEquals(listOf(ledger.rows.single().id), ledger.findIds)
            assertEquals(2, ledger.openCalls)
            val ready = portfolio as Portfolio.Ready
            assertEquals("$9,500.00", ready.usd)
            assertEquals("0.00978951 BTC", ready.btc)
            assertEquals("$9,999.99", ready.total)
        }

    @Test
    fun `3-1a X-11 a failed look-up stays Unknown and the next checkNow opens again`() =
        orderTest {
            ledger.saveMode = { SaveMode.UnknownNotSaved }
            openConfirm(Side.Buy, "500")
            confirm()
            assertEquals(OrderProblem.NotSure, isFailed().problem)
            assertEquals(1, ledger.openCalls)

            ledger.findFailure = IllegalStateException("The database cannot be read")
            act { checkNow() }

            assertEquals(
                OrderStep.Failed(OrderProblem.NotSure, null),
                order,
            )
            assertEquals(Portfolio.Failed(DataProblem.CannotOpen), portfolio)
            assertEquals(2, ledger.openCalls)
            assertEquals(1, ledger.findIds.size)

            ledger.findFailure = null
            act { checkNow() }

            assertEquals(
                OrderStep.Failed(
                    OrderProblem.SaveFailed,
                    BalanceTexts("$10,000.00", "0.00000000 BTC"),
                ),
                order,
            )
            assertEquals(3, ledger.openCalls)
            assertEquals(2, ledger.findIds.size)
            assertEquals("$10,000.00", (portfolio as Portfolio.Ready).usd)
            assertEquals(1, ledger.saveIds.size)
            assertTrue(ledger.rows.isEmpty())
        }

    @Test
    fun `3-1a checkNow stays Unknown when the database cannot open again`() =
        orderTest {
            ledger.saveMode = { SaveMode.UnknownNotSaved }
            openConfirm(Side.Buy, "500")
            confirm()
            ledger.nextOpen = OpenResult.CannotOpen

            act { checkNow() }

            assertEquals(OrderStep.Failed(OrderProblem.NotSure, null), order)
            assertEquals(Portfolio.Failed(DataProblem.CannotOpen), portfolio)
            assertEquals(2, ledger.openCalls)
            assertEquals(emptyList(), ledger.findIds)

            ledger.nextOpen = OpenResult.Ready
            act { checkNow() }

            assertEquals(
                OrderStep.Failed(
                    OrderProblem.SaveFailed,
                    BalanceTexts("$10,000.00", "0.00000000 BTC"),
                ),
                order,
            )
            assertEquals(3, ledger.openCalls)
            assertEquals(1, ledger.findIds.size)
        }

    @Test
    fun `3-1a a cancelled look-up is no answer and the next checkNow can still find it`() =
        orderTest {
            ledger.saveMode = { SaveMode.UnknownSaved }
            openConfirm(Side.Buy, "500")
            confirm()
            ledger.findFailure = CancellationException("The look-up was cancelled")

            act { checkNow() }

            assertEquals(OrderStep.Failed(OrderProblem.NotSure, null), order)
            assertEquals(2, ledger.openCalls)
            assertEquals(1, ledger.findIds.size)
            assertEquals("$9,500.00", (portfolio as Portfolio.Ready).usd)
            assertTrue(ledger.rows.single().outcome is Outcome.Filled)

            ledger.findFailure = null
            act { checkNow() }

            isFilled()
            assertEquals(2, ledger.findIds.size)
            assertEquals(1, ledger.rows.size)
        }

    @Test
    fun `3-1a a successful look-up after the order closed leaves it closed`() =
        orderTest {
            ledger.saveMode = { SaveMode.UnknownSaved }
            openConfirm(Side.Buy, "500")
            confirm()
            val gate = CompletableDeferred<Unit>()
            ledger.beforeFind = { gate.await() }

            act { checkNow() }
            assertEquals(OrderStep.Failed(OrderProblem.NotSure, null), order)
            act { closeOrder() }
            assertNull(order)
            gate.complete(Unit)
            test.runCurrent()

            assertNull(order)
            assertNull(banner)
            assertEquals(1, ledger.findIds.size)
            assertEquals("$9,500.00", (portfolio as Portfolio.Ready).usd)
        }

    @Test
    fun `3-1a a failed look-up after the order closed still reports ReadFailed`() =
        orderTest {
            ledger.saveMode = { SaveMode.UnknownNotSaved }
            openConfirm(Side.Buy, "500")
            confirm()
            val gate = CompletableDeferred<Unit>()
            ledger.beforeFind = { gate.await() }
            ledger.findFailure = IllegalStateException("The database cannot be read")

            act { checkNow() }
            act { closeOrder() }
            assertNull(order)
            gate.complete(Unit)
            test.runCurrent()

            assertNull(order)
            assertNull(banner)
            assertEquals(Portfolio.Failed(DataProblem.CannotOpen), portfolio)
            assertEquals(1, ledger.findIds.size)
        }

    @Test
    fun `3-1a no look-up runs after Start fresh`() =
        orderTest {
            ledger.saveMode = { SaveMode.UnknownNotSaved }
            openConfirm(Side.Buy, "500")
            confirm()
            assertEquals(OrderProblem.NotSure, isFailed().problem)
            ledger.nextFresh = OpenResult.Ready

            act { startFresh() }

            assertEquals(1, ledger.freshCalls)
            assertEquals(emptyList(), ledger.findIds)
            assertFalse(order is OrderStep.Filled)
            assertEquals("$10,000.00", (portfolio as Portfolio.Ready).usd)
            assertEquals("0.00000000 BTC", (portfolio as Portfolio.Ready).btc)

            act { checkNow() }

            assertEquals(emptyList(), ledger.findIds)
            assertFalse(order is OrderStep.Filled)
        }

    @Test
    fun `3-1a no new order until the database is open again after Unknown`() =
        orderTest {
            ledger.saveMode = { SaveMode.UnknownNotSaved }
            openConfirm(Side.Buy, "500")
            confirm()

            act { openTicket(Side.Buy) }
            assertEquals(OrderStep.Failed(OrderProblem.NotSure, null), order)

            act { closeOrder() }
            act { openTicket(Side.Sell) }
            assertNull(ticket)
            assertNull(order)
            act { typeAmount("500") }
            act { review() }
            act { confirm() }
            assertEquals(1, ledger.saveIds.size)
            assertNull(order)

            act { tryAgain() }
            assertTrue(portfolio is Portfolio.Ready)
            act { openTicket(Side.Sell) }
            assertNotNull(ticket)
            assertEquals(Side.Sell, ticket?.side)
        }

    @Test
    fun `3-1a the database is not opened again while the order is being saved`() =
        orderTest {
            val gate = CompletableDeferred<Unit>()
            ledger.beforeSave = { gate.await() }
            openConfirm(Side.Buy, "500")
            confirm()
            assertTrue(isOrderStepConfirm().isPlacing)
            assertEquals(1, ledger.openCalls)

            act { checkNow() }
            act { startFresh() }
            act { tryAgain() }

            assertEquals(1, ledger.openCalls)
            assertEquals(0, ledger.freshCalls)
            assertTrue(isOrderStepConfirm().isPlacing)
            gate.complete(Unit)
            test.runCurrent()
            isFilled()
            assertEquals(1, ledger.openCalls)
            assertEquals(1, ledger.rows.size)
        }
}
