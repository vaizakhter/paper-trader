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
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class OrderStepTest {
    // $500.00 at $51,075.05 buys floor(50,000 x 100,000,000 / 5,107,505) = 0.00978951 BTC (B-4).
    @Test
    fun `F-28 F-19 Confirm buy in USD shows exact signed numbers and balances after`() =
        orderTest {
            openConfirm(Side.Buy, "500")

            val step = isOrderStepConfirm()
            assertEquals(Side.Buy, step.side)
            assertEquals("$51,075.05", step.market.price)
            assertEquals(TicketNumber.About("+0.00978951 BTC"), step.quantity)
            assertEquals(TicketNumber.Exact("-$500.00"), step.total)
            assertEquals(TicketNumber.Exact("$9,500.00"), step.usdAfter)
            assertEquals(TicketNumber.About("0.00978951 BTC"), step.btcAfter)
            assertTrue(step.isConfirmOn)
            assertFalse(step.isPlacing)
            assertNull(step.problem)
            assertNull(banner)
        }

    // Buy 0.01 BTC costs ceil(1,000,000 x 5,107,505 / 100,000,000) = $510.76 (F-14).
    @Test
    fun `F-28 F-19 Confirm buy in BTC shows exact signed numbers and balances after`() =
        orderTest {
            openConfirm(Side.Buy, "0.01", AmountUnit.Btc)

            val step = isOrderStepConfirm()
            assertEquals(Side.Buy, step.side)
            assertEquals("$51,075.05", step.market.price)
            assertEquals(TicketNumber.Exact("+0.01000000 BTC"), step.quantity)
            assertEquals(TicketNumber.About("-$510.76"), step.total)
            assertEquals(TicketNumber.About("$9,489.24"), step.usdAfter)
            assertEquals(TicketNumber.Exact("0.01000000 BTC"), step.btcAfter)
            assertTrue(step.isConfirmOn)
            assertFalse(step.isPlacing)
            assertNull(step.problem)
        }

    // Sell $200 uses ceil(20,000 x 100,000,000 / 5,107,505) = 0.00391581 BTC (F-15).
    @Test
    fun `F-28 F-19 Confirm sell in USD shows exact signed numbers and balances after`() =
        orderTest(btcSats = 50_000_000) {
            openConfirm(Side.Sell, "200")

            val step = isOrderStepConfirm()
            assertEquals(Side.Sell, step.side)
            assertEquals("$51,075.05", step.market.price)
            assertEquals(TicketNumber.About("-0.00391581 BTC"), step.quantity)
            assertEquals(TicketNumber.Exact("+$200.00"), step.total)
            assertEquals(TicketNumber.Exact("$10,200.00"), step.usdAfter)
            assertEquals(TicketNumber.About("0.49608419 BTC"), step.btcAfter)
            assertTrue(step.isConfirmOn)
            assertNull(step.problem)
        }

    // Sell 0.005 BTC gives floor(500,000 x 5,107,505 / 100,000,000) = $255.37 (B-5).
    @Test
    fun `F-28 F-19 Confirm sell in BTC shows exact signed numbers and balances after`() =
        orderTest(btcSats = 50_000_000) {
            openConfirm(Side.Sell, "0.005", AmountUnit.Btc)

            val step = isOrderStepConfirm()
            assertEquals(Side.Sell, step.side)
            assertEquals("$51,075.05", step.market.price)
            assertEquals(TicketNumber.Exact("-0.00500000 BTC"), step.quantity)
            assertEquals(TicketNumber.About("+$255.37"), step.total)
            assertEquals(TicketNumber.About("$10,255.37"), step.usdAfter)
            assertEquals(TicketNumber.Exact("0.49500000 BTC"), step.btcAfter)
            assertTrue(step.isConfirmOn)
            assertNull(step.problem)
        }

    // $500.00 at $60,000.00 buys floor(50,000 x 100,000,000 / 6,000,000) = 0.00833333 BTC.
    @Test
    fun `F-28 Confirm follows the live price and the amount never changes`() =
        orderTest {
            openConfirm(Side.Buy, "500")

            price(6_000_000)

            val step = isOrderStepConfirm()
            assertEquals("$60,000.00", step.market.price)
            assertEquals(TicketNumber.About("+0.00833333 BTC"), step.quantity)
            assertEquals(TicketNumber.Exact("-$500.00"), step.total)
            assertEquals(TicketNumber.Exact("$9,500.00"), step.usdAfter)
            assertEquals(TicketNumber.About("0.00833333 BTC"), step.btcAfter)
            assertTrue(step.isConfirmOn)
            act { backToTicket() }
            assertEquals(TicketNumber.Exact("500"), ticket?.field)
        }

    // 0.19 BTC costs $9,704.26 at $51,075.05 and $10,070.00 at $53,000.00 (F-14).
    @Test
    fun `F-28 Confirm turns off with exact Short and on again`() =
        orderTest {
            openConfirm(Side.Buy, "0.19", AmountUnit.Btc)

            price(5_300_000)
            val short = isOrderStepConfirm()
            assertEquals(OrderProblem.Short("$70.00"), short.problem)
            assertFalse(short.isConfirmOn)

            price(STEP_PRICE)
            val back = isOrderStepConfirm()
            assertNull(back.problem)
            assertTrue(back.isConfirmOn)
            act { backToTicket() }
            assertEquals(TicketNumber.Exact("0.19"), ticket?.field)
        }

    // Buy 0.16666667 BTC costs $10,000.01 at $60,000.00; 0.16666666 costs exactly $10,000.00.
    @Test
    fun `F-28 Confirm Short starts at one cent and stays on when exactly covered`() =
        orderTest {
            openConfirm(Side.Buy, "0.16666666", AmountUnit.Btc)
            price(6_000_000)
            assertTrue(isOrderStepConfirm().isConfirmOn)

            act { backToTicket() }
            price(STEP_PRICE)
            act { typeAmount("0.16666667") }
            act { review() }
            price(6_000_000)
            val step = isOrderStepConfirm()
            assertEquals(OrderProblem.Short("$0.01"), step.problem)
            assertFalse(step.isConfirmOn)
        }

    // Sell $200 at $51,000.00 uses ceil(20,000 x 100,000,000 / 5,100,000) = 0.00392157 BTC.
    @Test
    fun `F-28 Confirm sell Short is exact in BTC down to one satoshi`() =
        orderTest(usdCents = 1_000_000, btcSats = 392_156) {
            openConfirm(Side.Sell, "200")
            price(5_100_000)

            val step = isOrderStepConfirm()
            assertEquals(OrderProblem.Short("0.00000001 BTC"), step.problem)
            assertFalse(step.isConfirmOn)
        }

    @Test
    fun `F-28 Confirm sell Short shows the full missing BTC amount`() =
        orderTest(btcSats = 391_581) {
            openConfirm(Side.Sell, "200")
            price(5_100_000)

            assertEquals(OrderProblem.Short("0.00000576 BTC"), isOrderStepConfirm().problem)
        }

    // 0.0001 BTC costs $5.11 at $51,075.05 and $4.90 at $49,000.00.
    @Test
    fun `F-28 Confirm turns off UnderMinimum and on again`() =
        orderTest {
            openConfirm(Side.Buy, "0.0001", AmountUnit.Btc)

            price(4_900_000)
            val under = isOrderStepConfirm()
            assertEquals(OrderProblem.UnderMinimum, under.problem)
            assertFalse(under.isConfirmOn)

            price(STEP_PRICE)
            val back = isOrderStepConfirm()
            assertNull(back.problem)
            assertTrue(back.isConfirmOn)
            act { backToTicket() }
            assertEquals(TicketNumber.Exact("0.0001"), ticket?.field)
        }

    // 4 satoshis sell for 4 cents at $1,000,000.00 and floor to 0 cents at $51,075.05.
    @Test
    fun `F-28 Confirm turns off TooSmall and on again`() =
        orderTest(btcSats = 4) {
            price(100_000_000)
            act { openTicket(Side.Sell) }
            act { chooseShare(Share.Max) }
            act { review() }
            assertTrue(isOrderStepConfirm().isConfirmOn)

            price(STEP_PRICE)
            val small = isOrderStepConfirm()
            assertEquals(OrderProblem.TooSmall, small.problem)
            assertFalse(small.isConfirmOn)

            price(100_000_000)
            val back = isOrderStepConfirm()
            assertNull(back.problem)
            assertTrue(back.isConfirmOn)
            act { backToTicket() }
            assertEquals(Share.Max, ticket?.share)
            assertEquals(Side.Sell, ticket?.side)
        }

    @Test
    fun `F-28 Confirm turns off when the price is not live and on again`() =
        orderTest {
            openConfirm(Side.Buy, "500")

            feed.drop()
            pass()
            val lost = isOrderStepConfirm()
            assertEquals(OrderProblem.PriceNotLive, lost.problem)
            assertFalse(lost.isConfirmOn)

            price(STEP_PRICE)
            val back = isOrderStepConfirm()
            assertNull(back.problem)
            assertTrue(back.isConfirmOn)
            act { backToTicket() }
            assertEquals(TicketNumber.Exact("500"), ticket?.field)
        }

    // $500.00 at $51,075.05 is 0.00978951 BTC (B-4), and balances move by that alone.
    @Test
    fun `M-9 F-18 confirm trades once at the live price of that moment`() =
        orderTest {
            price(5_100_000)
            openConfirm(Side.Buy, "500")
            price(STEP_PRICE)

            confirm()

            val filled = isFilled()
            assertEquals(Side.Buy, filled.side)
            assertEquals("+0.00978951 BTC", filled.quantity)
            assertEquals("$51,075.05", filled.price)
            assertEquals("-$500.00", filled.total)
            assertEquals("31 Dec 2026, 14:32:08", filled.time)
            assertEquals("$9,500.00", filled.usd)
            assertEquals("0.00978951 BTC", filled.btc)
            val row = ledger.rows.single()
            val outcome = assertIs<Outcome.Filled>(row.outcome)
            assertEquals(STEP_PRICE, outcome.price.cents)
            assertEquals(950_000L, outcome.usdAfter.value)
            assertEquals(978_951L, outcome.btcAfter.value)
            assertEquals(listOf(row.id), ledger.saveIds)
        }

    @Test
    fun `X-13 many taps on Confirm make one order and one receipt`() =
        orderTest {
            val gate = CompletableDeferred<Unit>()
            ledger.beforeSave = { gate.await() }
            openConfirm(Side.Buy, "500")

            repeat(5) { app.confirm() }
            test.runCurrent()
            val placing = isOrderStepConfirm()
            assertTrue(placing.isPlacing)
            assertFalse(placing.isConfirmOn)
            repeat(5) { act { confirm() } }
            assertEquals(listOf(true), ledger.saveIds.map { it.isNotEmpty() })

            gate.complete(Unit)
            test.runCurrent()
            isFilled()
            assertEquals(1, ledger.rows.size)
            assertEquals(1, ledger.saveIds.size)
            assertEquals(
                950_000L to 978_951L,
                ledger.wallet.value?.let {
                    it.usd.value to
                        it.btc.value
                },
            )
        }

    // L-3: the price is exactly 10 s old when Confirm is taken.
    @Test
    fun `L-3 F-18 an old price at Confirm is Failed PriceNotLive and no trade`() {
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
            val row = ledger.rows.single()
            assertEquals(Outcome.NotFilled(Reason.PriceLost), row.outcome)
            assertEquals(
                1_000_000L to 0L,
                ledger.wallet.value?.let { it.usd.value to it.btc.value },
            )
        }
    }

    // M-9: the order keeps the price at Confirm while the price moves during the save.
    @Test
    fun `F-28 M-9 a price change while saving never changes the order`() =
        orderTest {
            val gate = CompletableDeferred<Unit>()
            ledger.beforeSave = { gate.await() }
            openConfirm(Side.Buy, "500")
            confirm()

            price(6_000_000)
            val placing = isOrderStepConfirm()
            assertTrue(placing.isPlacing)
            assertEquals("$51,075.05", placing.market.price)
            assertEquals(TicketNumber.About("+0.00978951 BTC"), placing.quantity)
            assertEquals(TicketNumber.Exact("-$500.00"), placing.total)
            gate.complete(Unit)
            test.runCurrent()

            val filled = isFilled()
            assertEquals("$51,075.05", filled.price)
            assertEquals("+0.00978951 BTC", filled.quantity)
            val saved = assertIs<Outcome.Filled>(ledger.rows.single().outcome)
            assertEquals(STEP_PRICE, saved.price.cents)
        }

    @Test
    fun `F-19 F-23 F-76 Filled shows the saved trade after the price moves`() =
        orderTest {
            openConfirm(Side.Buy, "500")
            confirm()
            assertEquals("$9,999.99", (portfolio as Portfolio.Ready).total)

            price(6_000_000)

            val filled = isFilled()
            assertEquals(Side.Buy, filled.side)
            assertEquals("+0.00978951 BTC", filled.quantity)
            assertEquals("$51,075.05", filled.price)
            assertEquals("-$500.00", filled.total)
            assertEquals("31 Dec 2026, 14:32:08", filled.time)
            assertEquals("$9,500.00", filled.usd)
            assertEquals("0.00978951 BTC", filled.btc)
            val ready = portfolio as Portfolio.Ready
            assertEquals("$9,500.00", ready.usd)
            assertEquals("0.00978951 BTC", ready.btc)
            // 950,000 + floor(978,951 x 6,000,000 / 100,000,000) = 1,008,737 cents.
            assertEquals("$10,087.37", ready.total)
            assertEquals(PortfolioLine.Up("$87.37"), ready.line)
        }

    @Test
    fun `F-19 Filled sell shows the saved signs and new balances`() =
        orderTest(btcSats = 50_000_000) {
            openConfirm(Side.Sell, "0.005", AmountUnit.Btc)
            confirm()

            val filled = isFilled()
            assertEquals(Side.Sell, filled.side)
            assertEquals("-0.00500000 BTC", filled.quantity)
            assertEquals("$51,075.05", filled.price)
            assertEquals("+$255.37", filled.total)
            assertEquals("31 Dec 2026, 14:32:08", filled.time)
            assertEquals("$10,255.37", filled.usd)
            assertEquals("0.49500000 BTC", filled.btc)
        }
}
