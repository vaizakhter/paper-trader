package io.github.vaizakhter.papertrader.fakes

import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant

/** A clock that moves only when it is told to, so no test waits for real time (K-7). */
class FakeClock(
    private var time: Instant,
) : Clock {
    override fun now(): Instant = time

    fun moveBy(duration: Duration) {
        time += duration
    }
}
