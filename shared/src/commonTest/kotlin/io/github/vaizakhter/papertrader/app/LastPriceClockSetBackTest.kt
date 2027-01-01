package io.github.vaizakhter.papertrader.app

import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

internal class LastPriceClockSetBackTest {
    // F-25 in design.md: a save time in the future counts as due.
    @Test
    fun `F-25 the last price is due when the clock was set back`() {
        val savedAt = Instant.parse("2026-12-31T14:32:08Z")

        assertTrue(lastPriceIsDue(savedAt - 1.milliseconds, savedAt))
    }
}
