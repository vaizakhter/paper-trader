package io.github.vaizakhter.papertrader.app

import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

internal fun retryTime(
    now: Instant,
    left: Duration,
): Instant {
    val end = now + left
    val fullMinute = Instant.fromEpochSeconds(end.epochSeconds - end.epochSeconds.mod(60))
    return if (fullMinute < end) fullMinute + 1.minutes else fullMinute
}
