package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.money.AmountUnit
import io.github.vaizakhter.papertrader.money.Side
import io.github.vaizakhter.papertrader.orders.Share
import io.github.vaizakhter.papertrader.storage.Outcome
import io.github.vaizakhter.papertrader.storage.Reason
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class OrderStepResultTest {
    // 0.19 BTC costs $10,070.00 at $53,000.00, which is $70.00 more than $10,000.00 (F-14).
    @Test
    fun `F-56 Failed buy Short shows the exact missing dollars and unchanged balances`() =
        orderTest {
            openConfirm(Side.Buy, "0.19", AmountUnit.Btc)

            priceThenConfirm(5_300_000)

            assertEquals(
                OrderStep.Failed(
                    OrderProblem.Short("$70.00"),
                    BalanceTexts("$10,000.00", "0.00000000 BTC"),
                ),
                order,
            )
            assertEquals(Outcome.NotFilled(Reason.PriceMoved), ledger.rows.single().outcome)
            assertEquals(
                1_000_000L to 0L,
                ledger.wallet.value?.let { it.usd.value to it.btc.value },
            )
            assertEquals("$10,000.00", (portfolio as Portfolio.Ready).usd)
        }

    // Sell $200 at $51,000.00 uses 0.00392157 BTC, while the balance is 0.00391581 BTC.
    @Test
    fun `F-56 Failed sell Short shows the exact missing BTC and unchanged balances`() =
        orderTest(btcSats = 391_581) {
            openConfirm(Side.Sell, "200")

            priceThenConfirm(5_100_000)

            assertEquals(
                OrderStep.Failed(
                    OrderProblem.Short("0.00000576 BTC"),
                    BalanceTexts("$10,000.00", "0.00391581 BTC"),
                ),
                order,
            )
            assertEquals(
                391_581L,
                ledger.wallet.value
                    ?.btc
                    ?.value,
            )
        }

    // 0.0001 BTC costs $4.90 at $49,000.00, under the $5.00 minimum (F-11).
    @Test
    fun `F-56 Failed UnderMinimum shows unchanged balances`() =
        orderTest {
            openConfirm(Side.Buy, "0.0001", AmountUnit.Btc)

            priceThenConfirm(4_900_000)

            assertEquals(
                OrderStep.Failed(
                    OrderProblem.UnderMinimum,
                    BalanceTexts("$10,000.00", "0.00000000 BTC"),
                ),
                order,
            )
            assertEquals(Outcome.NotFilled(Reason.UnderMinimum), ledger.rows.single().outcome)
        }

    // 4 satoshis sell for 4 cents at $1,000,000.00 and floor to 0 cents at $51,075.05.
    @Test
    fun `F-56 Failed TooSmall shows unchanged balances`() =
        orderTest(btcSats = 4) {
            price(100_000_000)
            act { openTicket(Side.Sell) }
            act { chooseShare(Share.Max) }
            act { review() }
            assertTrue(isOrderStepConfirm().isConfirmOn)

            priceThenConfirm(STEP_PRICE)

            assertEquals(
                OrderStep.Failed(
                    OrderProblem.TooSmall,
                    BalanceTexts("$10,000.00", "0.00000004 BTC"),
                ),
                order,
            )
            assertEquals(Outcome.NotFilled(Reason.TooSmall), ledger.rows.single().outcome)
        }

    @Test
    fun `F-56 Failed PriceNotLive shows unchanged balances`() {
        val time = StepTimeSource()
        orderTest(timeSource = time) {
            openConfirm(Side.Buy, "500")

            time.advance(10.seconds)
            app.confirm()
            test.runCurrent()

            assertEquals(
                OrderStep.Failed(
                    OrderProblem.PriceNotLive,
                    BalanceTexts("$10,000.00", "0.00000000 BTC"),
                ),
                order,
            )
            assertFalse(ledger.rows.single().outcome is Outcome.Filled)
        }
    }

    @Test
    fun `F-56 X-10 Failed SaveFailed shows unchanged balances`() =
        orderTest {
            ledger.saveMode = { SaveMode.RefusedNotSaved }
            openConfirm(Side.Buy, "500")

            confirm()

            assertEquals(
                OrderStep.Failed(
                    OrderProblem.SaveFailed,
                    BalanceTexts("$10,000.00", "0.00000000 BTC"),
                ),
                order,
            )
            assertTrue(ledger.rows.isEmpty())
            assertEquals(
                1_000_000L to 0L,
                ledger.wallet.value?.let { it.usd.value to it.btc.value },
            )
            assertEquals("$10,000.00", (portfolio as Portfolio.Ready).usd)
        }

    @Test
    fun `F-56 X-11 Unknown Failed NotSure has no balances`() =
        orderTest {
            ledger.saveMode = { SaveMode.UnknownNotSaved }
            openConfirm(Side.Buy, "500")

            confirm()

            val failed = isFailed()
            assertEquals(OrderProblem.NotSure, failed.problem)
            assertNull(failed.balances)
            assertEquals(Portfolio.Failed(DataProblem.CannotOpen), portfolio)
            assertFalse(ledger.rows.any { it.outcome is Outcome.Filled })
        }

    // F-67: each popup creates a new key; Cancel throws its key away.
    @Test
    fun `F-53 F-67 Cancel from Confirm keeps the amount and a later order gets a new id`() =
        orderTest {
            openConfirm(Side.Buy, "500")
            act { backToTicket() }

            assertNull(order)
            assertEquals(TicketNumber.Exact("500"), ticket?.field)
            act { review() }
            confirm()
            isFilled()
            val first = ledger.rows.single().id
            act { closeOrder() }

            openConfirm(Side.Buy, "500")
            act { backToTicket() }
            act { review() }
            confirm()

            isFilled()
            assertEquals(2, ledger.rows.size)
            assertEquals(
                2,
                ledger.rows
                    .map { it.id }
                    .toSet()
                    .size,
            )
            assertTrue(first != ledger.rows.last().id)
        }

    @Test
    fun `F-56 Try again keeps the amount and the next order has a new id`() =
        orderTest {
            var first = true
            ledger.saveMode = {
                if (first) {
                    first = false
                    SaveMode.RefusedNotSaved
                } else {
                    SaveMode.Normal
                }
            }
            openConfirm(Side.Buy, "500")
            confirm()
            assertEquals(OrderProblem.SaveFailed, isFailed().problem)

            act { backToTicket() }
            assertNull(order)
            assertEquals(TicketNumber.Exact("500"), ticket?.field)
            act { review() }
            confirm()

            isFilled()
            assertEquals(2, ledger.saveIds.size)
            assertEquals(2, ledger.saveIds.toSet().size)
            assertEquals(ledger.saveIds[1], ledger.rows.single().id)
            assertEquals(
                950_000L to 978_951L,
                ledger.wallet.value?.let {
                    it.usd.value to
                        it.btc.value
                },
            )
        }

    @Test
    fun `F-76 F-23 home balances and total wait for the save and change with it`() =
        orderTest {
            val gate = CompletableDeferred<Unit>()
            ledger.beforeSave = { gate.await() }
            openConfirm(Side.Buy, "500")
            confirm()

            val before = portfolio as Portfolio.Ready
            assertEquals("$10,000.00", before.total)
            assertEquals("$10,000.00", before.usd)
            assertEquals("0.00000000 BTC", before.btc)
            assertTrue(isOrderStepConfirm().isPlacing)

            gate.complete(Unit)
            test.runCurrent()

            assertEquals("$9,999.99", (portfolio as Portfolio.Ready).total)
            assertEquals("$9,500.00", (portfolio as Portfolio.Ready).usd)
            assertEquals("0.00978951 BTC", (portfolio as Portfolio.Ready).btc)
            isFilled()
        }
}
