package io.github.vaizakhter.papertrader.fakes

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class FakeClockTest {
    @Test
    fun `K-7 the fake clock moves only when told`() {
        val start = Instant.parse("2026-12-31T14:32:08Z")
        val clock = FakeClock(start)

        val before = clock.now()
        clock.moveBy(10.seconds)

        assertEquals(start, before)
        assertEquals(Instant.parse("2026-12-31T14:32:18Z"), clock.now())
    }
}
