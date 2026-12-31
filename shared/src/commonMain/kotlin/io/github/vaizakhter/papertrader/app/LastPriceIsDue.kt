package io.github.vaizakhter.papertrader.app

import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private val TIME_BETWEEN_SAVES = 5.seconds

internal fun lastPriceIsDue(
    now: Instant,
    savedAt: Instant?,
): Boolean = savedAt == null || now < savedAt || now - savedAt >= TIME_BETWEEN_SAVES
