package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.money.Side
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

@OptIn(ExperimentalCoroutinesApi::class)
class OrderStepBannerTest {
    @Test
    fun `F-53 F-62 hide while placing puts the filled result in the banner only`() =
        orderTest {
            val gate = CompletableDeferred<Unit>()
            ledger.beforeSave = { gate.await() }
            openConfirm(Side.Buy, "500")
            confirm()

            act { hide() }
            assertNull(order)
            assertNull(banner)

            gate.complete(Unit)
            test.runCurrent()

            assertNull(order)
            val shown = assertIs<OrderStep.Filled>(banner)
            assertEquals("+0.00978951 BTC", shown.quantity)
            assertEquals("-$500.00", shown.total)
            assertEquals("$51,075.05", shown.price)
            assertEquals("$9,500.00", shown.usd)
            assertEquals("0.00978951 BTC", shown.btc)
            assertNoResultBothWays()
            assertEquals("$9,500.00", (portfolio as Portfolio.Ready).usd)

            act { openResult() }
            assertNull(banner)
            assertEquals(shown, order)
            assertNoResultBothWays()

            act { closeOrder() }
            assertNull(order)
            assertNull(banner)
        }

    @Test
    fun `F-62 F-56 hide while placing puts a failed result in the banner only`() =
        orderTest {
            val gate = CompletableDeferred<Unit>()
            ledger.beforeSave = {
                gate.await()
            }
            ledger.saveMode = { SaveMode.RefusedNotSaved }
            openConfirm(Side.Buy, "500")
            confirm()

            act { hide() }
            gate.complete(Unit)
            test.runCurrent()

            assertNull(order)
            val shown =
                OrderStep.Failed(
                    OrderProblem.SaveFailed,
                    BalanceTexts("$10,000.00", "0.00000000 BTC"),
                )
            assertEquals(shown, banner)
            assertNoResultBothWays()

            act { openResult() }
            assertNull(banner)
            assertEquals(shown, order)
            act { closeOrder() }
            assertNull(order)
            act { openTicket(Side.Buy) }
            assertEquals(TicketNumber.Exact(""), ticket?.field)
            assertNull(order)
        }

    @Test
    fun `F-62 bannerSeen removes the filled banner and the next ticket is fresh`() =
        orderTest {
            val gate = CompletableDeferred<Unit>()
            ledger.beforeSave = { gate.await() }
            openConfirm(Side.Buy, "500")
            confirm()
            act { hide() }
            gate.complete(Unit)
            test.runCurrent()
            assertIs<OrderStep.Filled>(banner)

            act { bannerSeen() }

            assertNull(banner)
            assertNull(order)
            act { openTicket(Side.Buy) }
            assertNull(order)
            assertEquals(TicketNumber.Exact(""), ticket?.field)
        }

    @Test
    fun `F-62 a banner that ends after its result was opened does not close the result`() =
        orderTest {
            val gate = CompletableDeferred<Unit>()
            ledger.beforeSave = { gate.await() }
            openConfirm(Side.Buy, "500")
            confirm()
            act { hide() }
            gate.complete(Unit)
            test.runCurrent()
            act { openResult() }
            val opened = isFilled()

            act { bannerSeen() }

            assertEquals(opened, order)
        }

    @Test
    fun `F-61 openTicket reopens a running order instead of a new ticket`() =
        orderTest {
            val gate = CompletableDeferred<Unit>()
            ledger.beforeSave = { gate.await() }
            openConfirm(Side.Buy, "500")
            confirm()
            act { hide() }

            act { openTicket(Side.Sell) }

            val placing = isOrderStepConfirm()
            assertEquals(Side.Buy, placing.side)
            assertTrue(placing.isPlacing)
            assertNull(banner)
            gate.complete(Unit)
            test.runCurrent()
            assertEquals(Side.Buy, isFilled().side)
            assertNull(banner)
            assertEquals(1, ledger.rows.size)
        }

    @Test
    fun `F-61 openTicket reopens an unseen filled result despite price moves and taps`() =
        orderTest {
            openConfirm(Side.Buy, "500")
            confirm()
            val filled = isFilled()

            price(6_000_000)
            act { openTicket(Side.Sell) }
            act { review() }
            act { confirm() }

            assertEquals(filled, order)
            assertNull(banner)
            assertEquals(1, ledger.rows.size)
            assertEquals(1, ledger.saveIds.size)
        }

    @Test
    fun `F-61 banner result reopens when Buy or Sell is tapped`() =
        orderTest {
            val gate = CompletableDeferred<Unit>()
            ledger.beforeSave = { gate.await() }
            openConfirm(Side.Buy, "500")
            confirm()
            act { hide() }
            gate.complete(Unit)
            test.runCurrent()
            val shown = assertIs<OrderStep.Filled>(banner)
            price(6_000_000)

            act { openTicket(Side.Sell) }

            assertNull(banner)
            assertEquals(shown, order)
            assertNoResultBothWays()
            act { closeOrder() }
            act { openTicket(Side.Sell) }
            assertEquals(TicketNumber.Exact(""), ticket?.field)
        }

    @Test
    fun `F-53 hide does nothing on Confirm and on a failed result`() =
        orderTest {
            ledger.saveMode = { SaveMode.RefusedNotSaved }
            openConfirm(Side.Buy, "500")

            act { hide() }
            assertIs<OrderStep.Confirm>(order)
            act { backToTicket() }
            assertEquals(TicketNumber.Exact("500"), ticket?.field)
            act { review() }

            confirm()
            act { hide() }
            assertEquals(OrderProblem.SaveFailed, isFailed().problem)
            assertNull(banner)
        }

    @Test
    fun `F-19 F-53 Filled stays until closeOrder and the next ticket opens empty`() =
        orderTest {
            openConfirm(Side.Buy, "500")
            confirm()
            isFilled()

            pass(1.minutes)
            isFilled()
            act { closeOrder() }
            assertNull(order)
            act { openTicket(Side.Sell) }
            assertEquals(Side.Sell, ticket?.side)
            assertEquals(TicketNumber.Exact(""), ticket?.field)
            assertNull(order)
        }

    @Test
    fun `F-63 F-62 a result that arrives in the background shows when the app returns`() =
        orderTest {
            val gate = CompletableDeferred<Unit>()
            ledger.beforeSave = { gate.await() }
            openConfirm(Side.Buy, "500")
            confirm()
            act { hide() }
            act { enterBackground() }

            gate.complete(Unit)
            test.runCurrent()
            act { enterForeground() }

            assertIs<OrderStep.Filled>(banner)
            assertNull(order)
            assertNoResultBothWays()
        }
}
