package io.github.vaizakhter.papertrader.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

// By hand from 2.3 and design.md: now + left, rounded up to the next full minute.
class RetryTimeTest {
    private val now = Instant.parse("2026-12-31T14:33:00Z")
    private val at1435 = Instant.parse("2026-12-31T14:35:00Z")

    @Test
    fun `2_3 a wait that ends on a full minute keeps that minute`() {
        assertEquals(at1435, retryTime(now, 120.seconds))
    }

    @Test
    fun `2_3 a wait that ends inside a minute is rounded up`() {
        assertEquals(at1435, retryTime(now, 119_999.milliseconds))
        assertEquals(at1435, retryTime(now, 60_001.milliseconds))
        assertEquals(at1435, retryTime(now + 1.milliseconds, 60.seconds))
    }

    @Test
    fun `2_3 a wait can end on the next day`() {
        assertEquals(
            Instant.parse("2027-01-01T00:00:00Z"),
            retryTime(Instant.parse("2026-12-31T23:59:30Z"), 1.seconds),
        )
    }
}
