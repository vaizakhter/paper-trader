package io.github.vaizakhter.papertrader.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

internal class LastPriceIsDueTest {
    private val savedAt = Instant.parse("2026-12-31T14:32:08Z")

    @Test
    fun `F-25 the last price is due from 5 s after the last save`() {
        for ((age, due) in listOf(0 to false, 4_999 to false, 5_000 to true, 5_001 to true)) {
            assertEquals(due, lastPriceIsDue(savedAt + age.milliseconds, savedAt), "$age ms")
        }
    }

    @Test
    fun `F-25 the last price is due when none was saved`() {
        assertEquals(true, lastPriceIsDue(savedAt, null))
    }
}
