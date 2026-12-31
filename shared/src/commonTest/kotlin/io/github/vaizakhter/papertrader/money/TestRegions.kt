package io.github.vaizakhter.papertrader.money

import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

// Source: "Region examples". The table has no time zones, so those are chosen here.
internal val unitedStates =
    Region(
        decimalPoint = '.',
        thousands = ',',
        lastGroup = 3,
        otherGroups = 3,
        clock24 = false,
        offsetAt = { (-5).hours },
    )

internal val germany =
    Region(
        decimalPoint = ',',
        thousands = '.',
        lastGroup = 3,
        otherGroups = 3,
        clock24 = true,
        offsetAt = ::germanOffset,
    )

internal val india =
    Region(
        decimalPoint = '.',
        thousands = ',',
        lastGroup = 3,
        otherGroups = 2,
        clock24 = false,
        offsetAt = { 5.hours + 30.minutes },
    )

// iOS writes a narrow no-break space in France and a curly apostrophe in Switzerland.
internal val france = germany.copy(thousands = '\u202F')
internal val switzerland = germany.copy(decimalPoint = '.', thousands = '\u2019')

// iOS writes these two separators where Arabic digits are used.
internal val arabic = germany.copy(decimalPoint = '\u066B', thousands = '\u066C')

internal val allRegions = listOf(unitedStates, germany, india, france, switzerland, arabic)

// Source: summer time in Germany ended on 25 October 2026 at 01:00 UTC.
private fun germanOffset(at: Instant): Duration =
    if (at < Instant.parse("2026-10-25T01:00:00Z")) 2.hours else 1.hours
