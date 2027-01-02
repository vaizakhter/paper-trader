package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Side
import io.github.vaizakhter.papertrader.orders.DayHeading
import io.github.vaizakhter.papertrader.orders.OrderState
import io.github.vaizakhter.papertrader.orders.usd
import io.github.vaizakhter.papertrader.storage.OpenResult
import io.github.vaizakhter.papertrader.storage.OrderFilter
import io.github.vaizakhter.papertrader.storage.OrderRequest
import io.github.vaizakhter.papertrader.storage.Reason
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

class HistoryReadAgainTest {
    @Test
    fun `F-64 the running order keeps its time when the page changes later`() =
        historyTest {
            act { openHistory() }
            val gate = holdSave()
            trade()
            waitUntil("2026-12-31T14:48:20Z")

            act { chooseFilter(OrderFilter.Buys) }

            assertEquals("14:46", running?.time)
            finish(gate)
        }

    @Test
    fun `M-11 a not filled order that cannot be found is read from the saved orders again`() =
        historyTest(seed = { givenBuys(2) }) {
            act { openHistory() }
            ledger.forceReason = Reason.PriceMoved
            ledger.findFailure = IllegalStateException("not readable now")

            trade()

            assertNull(running)
            assertNumbers(listOf(3, 2, 1))
            assertIs<CardOutcome.NotFilled>(cards.first().outcome)
        }

    @Test
    fun `F-44 an unknown order shows no old rows when the database cannot be opened`() =
        historyTest(seed = { givenBuys(2) }) {
            act { openHistory() }
            ledger.saveMode = { SaveMode.UnknownSaved }
            trade()
            assertNumbers(listOf(2, 1))
            ledger.nextOpen = OpenResult.CannotOpen

            act { checkNow() }

            assertEquals(HistoryList.Failed, history.list)
        }

    @Test
    fun `F-72 an open page follows a new time zone at once and its new midnight`() =
        historyTest(seed = { given(at = "2026-12-31T14:00:00Z") }) {
            act { openHistory() }
            assertEquals("14:00", cards.single().time)

            act { changeRegion(STEP_REGION.copy(offsetAt = { (-5).hours })) }

            assertEquals("09:00", cards.single().time)
            waitUntil("2027-01-01T00:00:01Z")
            assertEquals(DayHeading.Today, cards.single().heading)
            waitUntil("2027-01-01T05:00:01Z")
            assertEquals(DayHeading.Yesterday, cards.single().heading)
        }

    @Test
    fun `F-72 an open page follows a new time zone where midnight comes earlier`() =
        historyTest(seed = { given(at = "2026-12-31T14:00:00Z") }) {
            act { openHistory() }

            act { changeRegion(STEP_REGION.copy(offsetAt = { 5.hours })) }

            waitUntil("2026-12-31T19:00:01Z")
            assertEquals(DayHeading.Yesterday, cards.single().heading)
        }

    @Test
    fun `SM-7 an order without a price shows no running card`() {
        val order = OrderRequest("lost", Side.Buy, usd(500), false)
        val at = Instant.parse(HISTORY_NOW)

        assertNotNull(
            runningOrder(OrderState.Submitting(order, Price(STEP_PRICE)), at, STEP_REGION),
        )
        assertNull(runningOrder(OrderState.Submitting(order, null), at, STEP_REGION))
    }

    @Test
    fun `F-64 a page that opens again never starts with the old rows`() =
        historyTest(seed = { givenBuys(2) }) {
            act { openHistory() }
            act { chooseFilter(OrderFilter.Buys) }
            act { closeHistory() }

            app.openHistory()

            assertEquals(HistoryScreen(OrderFilter.All, null, HistoryList.Loading), history)
        }
}
