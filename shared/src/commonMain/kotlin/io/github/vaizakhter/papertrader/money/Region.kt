package io.github.vaizakhter.papertrader.money

import kotlin.time.Duration
import kotlin.time.Instant

data class Region(
    val decimalPoint: Char,
    val thousands: Char,
    val lastGroup: Int,
    val otherGroups: Int,
    val clock24: Boolean,
    val offsetAt: (Instant) -> Duration,
)
