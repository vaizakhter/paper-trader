package io.github.vaizakhter.papertrader.fakes

import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant

class FakeClock(
    private var time: Instant,
) : Clock {
    override fun now(): Instant = time

    fun moveBy(duration: Duration) {
        time += duration
    }
}
