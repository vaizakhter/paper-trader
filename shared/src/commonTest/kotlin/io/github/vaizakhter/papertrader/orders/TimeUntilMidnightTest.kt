package io.github.vaizakhter.papertrader.orders

import io.github.vaizakhter.papertrader.app.STEP_REGION
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class TimeUntilMidnightTest {
    private val forwardAtMidnight =
        STEP_REGION.copy(
            offsetAt = { if (it < Instant.parse("2026-03-28T22:00:00Z")) 2.hours else 3.hours },
        )
    private val backAtMidnight =
        STEP_REGION.copy(
            offsetAt = { if (it < Instant.parse("2026-10-24T21:00:00Z")) 3.hours else 2.hours },
        )

    // 28 March ends at 22:00 UTC. Then the clock shows 01:00 at once.
    @Test
    fun `F-72 midnight is ahead when summer time starts at midnight`() {
        val zone = forwardAtMidnight

        assertEquals(30.minutes, timeUntilMidnight(Instant.parse("2026-03-28T21:30:00Z"), zone))
        assertEquals(90.minutes, timeUntilMidnight(Instant.parse("2026-03-28T20:30:00Z"), zone))
        assertEquals(23.hours, timeUntilMidnight(Instant.parse("2026-03-28T22:00:00Z"), zone))
    }

    // The hour from 23:00 comes twice, so 24 October ends at 22:00 UTC.
    @Test
    fun `F-72 midnight comes after the repeated hour when summer time ends at midnight`() {
        val zone = backAtMidnight

        assertEquals(90.minutes, timeUntilMidnight(Instant.parse("2026-10-24T20:30:00Z"), zone))
        assertEquals(30.minutes, timeUntilMidnight(Instant.parse("2026-10-24T21:30:00Z"), zone))
    }
}
