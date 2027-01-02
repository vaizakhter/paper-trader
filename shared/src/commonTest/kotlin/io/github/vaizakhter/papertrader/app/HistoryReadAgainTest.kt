package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.storage.OrderFilter
import io.github.vaizakhter.papertrader.storage.Reason
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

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
}
