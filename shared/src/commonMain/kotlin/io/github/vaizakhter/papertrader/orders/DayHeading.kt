package io.github.vaizakhter.papertrader.orders

import io.github.vaizakhter.papertrader.money.Region
import io.github.vaizakhter.papertrader.money.dateText
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

internal sealed interface DayHeading {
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

private fun localDay(
    at: Instant,
    region: Region,
): Long = (at + region.offsetAt(at)).epochSeconds.floorDiv(1.days.inWholeSeconds)
