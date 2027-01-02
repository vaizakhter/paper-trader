package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.orders.DayHeading
import io.github.vaizakhter.papertrader.storage.OpenResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours

@OptIn(ExperimentalCoroutinesApi::class)
class HistoryStartOverTest {
    private fun HistoryApp.loadSecondPageSlowly() {
        act { openHistory() }
        assertNumbers(51L downTo 2)
        pages.isHeld = true
        act { rowsLeftBelow(10) }
        assertEquals(ListEnd.LoadingMore, orders.end)
    }

    @Test
    fun `F-44 Start fresh clears the page and ignores a late page`() =
        historyTest(seed = { givenBuys(51) }) {
            loadSecondPageSlowly()
            ledger.saveMode = { SaveMode.UnknownNotSaved }
            trade()
            act { closeOrder() }

            act { startFresh() }

            assertEquals(HistoryList.Loading, history.list)
            releaseOldestPage()
            assertEquals(HistoryList.Loading, history.list)
            releaseAllPages()
            assertEquals(HistoryList.Empty(hasAnyOrder = false), history.list)
        }

    @Test
    fun `F-44 Check now starts again from the first page and ignores a late page`() =
        historyTest(seed = { givenBuys(51) }) {
            loadSecondPageSlowly()
            ledger.saveMode = { SaveMode.UnknownSaved }
            trade()
            assertNumbers(51L downTo 2)

            act { checkNow() }

            assertEquals(HistoryList.Loading, history.list)
            releaseOldestPage()
            assertEquals(HistoryList.Loading, history.list)
            releaseAllPages()
            assertNumbers(52L downTo 3)
        }

    @Test
    fun `F-44 Try again starts again from the first page and ignores a late page`() =
        historyTest(seed = { givenBuys(51) }) {
            loadSecondPageSlowly()
            ledger.saveMode = { SaveMode.UnknownNotSaved }
            trade()
            act { closeOrder() }

            act { tryAgain() }

            assertEquals(HistoryList.Loading, history.list)
            releaseOldestPage()
            assertEquals(HistoryList.Loading, history.list)
            releaseAllPages()
            assertNumbers(51L downTo 2)
        }

    @Test
    fun `F-44 Try again shows the orders once the database opens`() =
        historyTest(
            seed = {
                givenBuys(2)
                ledger.nextOpen = OpenResult.CannotOpen
            },
        ) {
            act { openHistory() }
            assertEquals(HistoryList.Failed, history.list)
            ledger.nextOpen = OpenResult.Ready

            act { tryAgain() }

            assertNumbers(listOf(2, 1))
        }

    @Test
    fun `F-64 no page is requested before the page opens`() =
        historyTest(seed = { givenBuys(2) }) {
            trade()
            assertEquals(0, pages.asked)

            act { openHistory() }

            assertNumbers(listOf(3, 2, 1))
        }

    @Test
    fun `F-64 no page is requested after the page closes and new orders show when it reopens`() =
        historyTest(seed = { givenBuys(2) }) {
            act { openHistory() }
            assertNumbers(listOf(2, 1))
            act { closeHistory() }
            val asked = pages.asked

            trade()
            act { closeOrder() }
            ledger.saveMode = { SaveMode.UnknownSaved }
            trade()
            act { checkNow() }
            act { enterBackground() }
            act { enterForeground() }

            assertEquals(asked, pages.asked)
            act { openHistory() }
            assertNumbers(listOf(4, 3, 2, 1))
        }

    @Test
    fun `F-72 midnight changes nothing after the page closes`() =
        historyTest(now = "2026-12-31T23:58:00Z", seed = { givenBuys(1) }) {
            act { openHistory() }
            assertEquals(listOf(1L to DayHeading.Today), headings)
            act { closeHistory() }
            val closed = history

            waitUntil("2027-01-01T00:01:00Z")

            assertEquals(closed, history)
        }

    @Test
    fun `F-72 no timer keeps running after the page closes`() =
        historyTest(seed = { givenBuys(1) }) {
            act { openHistory() }
            assertNumbers(listOf(1))
            act { closeHistory() }
            act { enterBackground() }
            val before = test.testScheduler.currentTime

            test.advanceUntilIdle()

            // Midnight is more than 9 hours away.
            val waited = test.testScheduler.currentTime - before
            assertTrue(waited < 1.hours.inWholeMilliseconds, "A timer ran for $waited ms")
        }
}
