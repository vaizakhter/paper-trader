package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.money.AmountUnit
import io.github.vaizakhter.papertrader.money.Side
import io.github.vaizakhter.papertrader.storage.OrderFilter
import io.github.vaizakhter.papertrader.storage.Reason
import kotlinx.coroutines.CompletableDeferred
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class HistoryRunningOrderTest {
    private val buy500 = RunningOrder(Side.Buy, "14:46", "$51,075.05", "$500.00")

    // M-9: the price at Confirm counts, not the one from when the popup opened.
    @Test
    fun `F-64 the running order keeps the price and time of the tap until it is filled`() =
        historyTest {
            act { openHistory() }
            price(5_100_000)
            openConfirm()
            price(STEP_PRICE)
            assertNull(running)
            val gate = holdSave()

            act { confirm() }

            assertEquals(buy500, running)
            assertEquals(HistoryList.Empty(hasAnyOrder = false), history.list)
            price(6_000_000)
            waitUntil("2026-12-31T14:48:20Z")
            assertEquals(buy500, running)

            finish(gate)

            assertNull(running)
            val card = cards.single()
            assertEquals(1, card.number)
            assertEquals("$51,075.05", assertIs<CardOutcome.Filled>(card.outcome).price)
        }

    // 0.1715 BTC costs $8,759.38 at $51,075.05, which $10,000.00 covers.
    @Test
    fun `F-64 the running order shows an amount that was typed in BTC`() =
        historyTest {
            act { openHistory() }
            openConfirm(Side.Buy, "0.1715", AmountUnit.Btc)
            val gate = holdSave()

            act { confirm() }

            assertEquals(buy500.copy(amount = "0.17150000 BTC"), running)
            finish(gate)
            assertNull(running)
        }

    @Test
    fun `F-64 a page opened while a sell runs shows it above the saved orders`() =
        historyTest(btcSats = 50_000_000, seed = { givenBuys(2) }) {
            val gate = holdSave()
            trade(Side.Sell, "200")
            act { hide() }

            act { openHistory() }

            assertEquals(RunningOrder(Side.Sell, "14:46", "$51,075.05", "$200.00"), running)
            assertNumbers(listOf(2, 1))
            finish(gate)
            assertNull(running)
            assertNumbers(listOf(3, 2, 1))
            assertEquals(Side.Sell, cards.first().side)
        }

    @Test
    fun `F-71 the running order shows under every filter`() =
        historyTest(seed = { givenBuys(2) }) {
            act { openHistory() }
            val gate = holdSave()
            trade()

            for (filter in OrderFilter.entries.reversed()) {
                act { chooseFilter(filter) }
                assertEquals(filter, history.filter)
                assertEquals(buy500, running)
            }

            act { chooseFilter(OrderFilter.Sells) }
            finish(gate)
            assertNull(running)
            assertEquals(HistoryList.Empty(hasAnyOrder = true), history.list)
        }

    // Source: the table of reasons in "Order history layout and details".
    @Test
    fun `SM-7 a not filled order becomes one card with its reason`() =
        historyTest {
            val expected =
                listOf(
                    Reason.PriceMoved to NotFilledReason.PriceMoved,
                    Reason.UnderMinimum to NotFilledReason.PriceMoved,
                    Reason.TooSmall to NotFilledReason.PriceMoved,
                    Reason.PriceLost to NotFilledReason.ConnectionDropped,
                    Reason.SaveFailed to NotFilledReason.DidNotGoThrough,
                )
            act { openHistory() }
            expected.forEachIndexed { index, (saved, shown) ->
                ledger.forceReason = saved
                val gate = holdSave()
                trade()
                assertEquals(buy500, running)

                finish(gate)

                assertNull(running)
                assertNumbers((index + 1L) downTo 1)
                val outcome = assertIs<CardOutcome.NotFilled>(cards.first().outcome)
                assertEquals(shown, outcome.reason, "$saved")
                assertEquals("$500.00", outcome.amount)
                act { closeOrder() }
            }
        }

    @Test
    fun `SM-7 a not filled order that the opened page already has is not added again`() =
        historyTest {
            val gate = CompletableDeferred<Unit>()
            ledger.beforeFind = { gate.await() }
            ledger.forceReason = Reason.PriceMoved
            trade()
            act { openHistory() }
            assertNumbers(listOf(1))

            finish(gate)

            assertNumbers(listOf(1))
            assertNull(running)
        }

    @Test
    fun `SM-7 an order that could not be saved or is unknown just goes away`() {
        for (mode in listOf(
            SaveMode.RefusedNotSaved,
            SaveMode.UnknownNotSaved,
            SaveMode.UnknownSaved,
        )) {
            historyTest(seed = { givenBuys(2) }) {
                act { openHistory() }
                val before = history
                assertNumbers(listOf(2, 1))
                ledger.saveMode = { mode }
                val gate = holdSave()
                trade()
                assertNotNull(running)

                finish(gate)

                assertEquals(before, history, "$mode")
            }
        }
    }

    @Test
    fun `X-11 Check now that finds the order shows it once`() {
        for (reason in listOf(null, Reason.PriceMoved)) {
            historyTest(seed = { givenBuys(2) }) {
                act { openHistory() }
                ledger.saveMode = { SaveMode.UnknownSaved }
                ledger.forceReason = reason
                trade()
                assertNumbers(listOf(2, 1))

                act { checkNow() }

                assertNumbers(listOf(3, 2, 1))
                assertNull(running)
                when (reason) {
                    null -> assertIs<CardOutcome.Filled>(cards.first().outcome)
                    else -> assertIs<CardOutcome.NotFilled>(cards.first().outcome)
                }
            }
        }
    }

    @Test
    fun `X-11 Check now that does not find the order adds nothing`() =
        historyTest(seed = { givenBuys(2) }) {
            act { openHistory() }
            ledger.saveMode = { SaveMode.UnknownNotSaved }
            trade()

            act { checkNow() }

            assertNumbers(listOf(2, 1))
            assertNull(running)
        }
}
