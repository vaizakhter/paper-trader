package io.github.vaizakhter.papertrader.orders

import io.github.vaizakhter.papertrader.money.Region
import io.github.vaizakhter.papertrader.money.dateText
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

sealed interface DayHeading {
    data object Today : DayHeading

    data object Yesterday : DayHeading

    data class On(
        val date: String,
    ) : DayHeading
}

internal fun dayHeading(
    at: Instant,
    now: Instant,
    region: Region,
): DayHeading =
    when (localDay(now, region) - localDay(at, region)) {
        0L -> DayHeading.Today
        1L -> DayHeading.Yesterday
        else -> DayHeading.On(dateText(at, region))
    }

// The clock may change before midnight, for summer time, so that night is an hour shorter or longer.
internal fun timeUntilMidnight(
    now: Instant,
    region: Region,
): Duration {
    val offset = region.offsetAt(now)
    val left = (localDay(now, region) + 1).days - (now + offset - Instant.fromEpochSeconds(0))
    val moved = left - (region.offsetAt(now + left) - offset)
    return if (localDay(now + moved, region) > localDay(now, region)) moved else left
}

private fun localDay(
    at: Instant,
    region: Region,
): Long = (at + region.offsetAt(at)).epochSeconds.floorDiv(1.days.inWholeSeconds)
