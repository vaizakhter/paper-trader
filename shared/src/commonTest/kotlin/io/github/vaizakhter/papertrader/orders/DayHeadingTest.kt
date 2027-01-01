package io.github.vaizakhter.papertrader.orders

import io.github.vaizakhter.papertrader.money.Region
import io.github.vaizakhter.papertrader.money.germany
import io.github.vaizakhter.papertrader.money.india
import io.github.vaizakhter.papertrader.money.unitedStates
import io.github.vaizakhter.papertrader.orders.DayHeading.On
import io.github.vaizakhter.papertrader.orders.DayHeading.Today
import io.github.vaizakhter.papertrader.orders.DayHeading.Yesterday
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** Expected days: by hand from F-72, as UTC plus the offset of the region at that moment. */
internal class DayHeadingTest {
    private val utc = germany.copy(offsetAt = { 0.hours })
    private val newfoundland = unitedStates.copy(offsetAt = { -(3.hours + 30.minutes) })

    // Summer time in Germany started on 29 March 2026 at 01:00 UTC.
    private val germanSpring =
        germany.copy(
            offsetAt = { if (it < Instant.parse("2026-03-29T01:00:00Z")) 1.hours else 2.hours },
        )

    // Chosen here: clocks that change at midnight itself. 29 March starts at 01:00, and the last
    // hour of 24 October comes twice.
    private val forwardAtMidnight =
        germany.copy(
            offsetAt = { if (it < Instant.parse("2026-03-28T22:00:00Z")) 2.hours else 3.hours },
        )
    private val backAtMidnight =
        germany.copy(
            offsetAt = { if (it < Instant.parse("2026-10-24T21:00:00Z")) 3.hours else 2.hours },
        )

    private fun check(
        region: Region,
        now: String,
        vararg expected: Pair<String, DayHeading>,
    ) {
        for ((at, heading) in expected) {
            val shown = dayHeading(Instant.parse(at), Instant.parse(now), region)
            assertEquals(heading, shown, "$at at $now")
        }
    }

    @Test
    fun `F-72 the first and last millisecond of each day`() {
        check(
            utc,
            "2026-12-31T12:00:00Z",
            "2026-12-31T23:59:59.999Z" to Today,
            "2026-12-31T00:00:00Z" to Today,
            "2026-12-30T23:59:59.999Z" to Yesterday,
            "2026-12-30T00:00:00Z" to Yesterday,
            "2026-12-29T23:59:59.999Z" to On("29 Dec 2026"),
            "2026-12-01T12:00:00Z" to On("1 Dec 2026"),
            "2025-12-31T12:00:00Z" to On("31 Dec 2025"),
        )
    }

    @Test
    fun `F-72 midnight of each region starts its day`() {
        // Midnight is 05:00 UTC at -5:00 and 03:30 UTC at -3:30.
        for ((region, midnight) in listOf(unitedStates to "05:00", newfoundland to "03:30")) {
            check(
                region,
                "2026-12-31T12:00:00Z",
                "2026-12-31T$midnight:00Z" to Today,
                "2026-12-30T$midnight:00Z" to Yesterday,
                "2026-12-29T$midnight:00Z" to On("29 Dec 2026"),
            )
        }
        check(unitedStates, "2026-12-31T12:00:00Z", "2026-12-31T04:59:59.999Z" to Yesterday)
        check(newfoundland, "2026-12-31T12:00:00Z", "2026-12-31T03:29:59.999Z" to Yesterday)
        // Midnight is 18:30 UTC of the day before at +5:30.
        check(
            india,
            "2026-12-31T12:00:00Z",
            "2026-12-30T18:30:00Z" to Today,
            "2026-12-30T18:29:59.999Z" to Yesterday,
            "2026-12-29T18:30:00Z" to Yesterday,
            "2026-12-29T18:29:59.999Z" to On("29 Dec 2026"),
        )
    }

    @Test
    fun `F-72 Today becomes Yesterday when midnight passes`() {
        val at = "2026-12-31T12:00:00Z"
        check(utc, "2026-12-31T23:59:59.999Z", at to Today)
        check(utc, "2027-01-01T00:00:00Z", at to Yesterday)
        check(utc, "2027-01-01T23:59:59.999Z", at to Yesterday)
        check(utc, "2027-01-02T00:00:00Z", at to On("31 Dec 2026"))
        check(india, "2026-12-31T18:29:59.999Z", at to Today)
        check(india, "2026-12-31T18:30:00Z", at to Yesterday)
        check(india, "2027-01-01T18:30:00Z", at to On("31 Dec 2026"))
    }

    @Test
    fun `F-72 the day before the first of a month`() {
        // Source: the calendar. 2028 is a leap year and 2027 is not.
        check(
            utc,
            "2027-03-01T00:00:00Z",
            "2027-02-28T00:00:00Z" to Yesterday,
            "2027-02-27T23:59:59.999Z" to On("27 Feb 2027"),
        )
        check(
            utc,
            "2028-03-01T00:00:00Z",
            "2028-02-29T00:00:00Z" to Yesterday,
            "2028-02-28T23:59:59.999Z" to On("28 Feb 2028"),
        )
        check(utc, "2026-12-01T12:00:00Z", "2026-11-30T12:00:00Z" to Yesterday)
    }

    // F-72 and F-24: a phone clock that was set back leaves orders with a later day.
    @Test
    fun `F-72 a day after today shows its date`() {
        check(
            utc,
            "2026-12-31T12:00:00Z",
            "2027-01-01T00:00:00Z" to On("1 Jan 2027"),
            "2027-01-02T12:00:00Z" to On("2 Jan 2027"),
        )
    }

    @Test
    fun `F-72 the day of 23 hours`() {
        // 29 March is from 28 March 23:00 UTC until 29 March 22:00 UTC.
        val lastOfSaturday = "2026-03-28T22:59:59.999Z"
        val firstOfSunday = "2026-03-28T23:00:00Z"
        val lastOfSunday = "2026-03-29T21:59:59.999Z"
        val firstOfMonday = "2026-03-29T22:00:00Z"
        for (now in listOf(firstOfSunday, lastOfSunday)) {
            check(
                germanSpring,
                now,
                firstOfSunday to Today,
                lastOfSunday to Today,
                lastOfSaturday to Yesterday,
                "2026-03-27T23:00:00Z" to Yesterday,
                "2026-03-27T22:59:59.999Z" to On("27 Mar 2026"),
            )
        }
        // 24 hours before 00:00 and 00:30 on Monday is still Saturday.
        for (now in listOf(firstOfMonday, "2026-03-29T22:30:00Z", "2026-03-30T21:59:59.999Z")) {
            check(
                germanSpring,
                now,
                firstOfMonday to Today,
                firstOfSunday to Yesterday,
                lastOfSunday to Yesterday,
                lastOfSaturday to On("28 Mar 2026"),
            )
        }
    }

    @Test
    fun `F-72 the day of 25 hours`() {
        // 25 October is from 24 October 22:00 UTC until 25 October 23:00 UTC.
        val lastOfSaturday = "2026-10-24T21:59:59.999Z"
        val firstOfSunday = "2026-10-24T22:00:00Z"
        val lastOfSunday = "2026-10-25T22:59:59.999Z"
        val firstOfMonday = "2026-10-25T23:00:00Z"
        // 24 hours before the last half hour of Sunday is still Sunday.
        for (now in listOf(firstOfSunday, "2026-10-25T22:30:00Z", lastOfSunday)) {
            check(
                germany,
                now,
                firstOfSunday to Today,
                lastOfSunday to Today,
                lastOfSaturday to Yesterday,
                "2026-10-23T22:00:00Z" to Yesterday,
                "2026-10-23T21:59:59.999Z" to On("23 Oct 2026"),
            )
        }
        for (now in listOf(firstOfMonday, "2026-10-26T22:59:59.999Z")) {
            check(
                germany,
                now,
                firstOfMonday to Today,
                firstOfSunday to Yesterday,
                lastOfSunday to Yesterday,
                lastOfSaturday to On("24 Oct 2026"),
            )
        }
    }

    @Test
    fun `F-72 a clock that changes at midnight`() {
        // 28 March ends at 22:00 UTC, and 29 March lasts until 21:00 UTC.
        for (now in listOf("2026-03-28T22:00:00Z", "2026-03-29T20:59:59.999Z")) {
            check(
                forwardAtMidnight,
                now,
                "2026-03-28T22:00:00Z" to Today,
                "2026-03-28T21:59:59.999Z" to Yesterday,
                "2026-03-27T22:00:00Z" to Yesterday,
                "2026-03-27T21:59:59.999Z" to On("27 Mar 2026"),
            )
        }
        // 24 October is from 23 October 21:00 UTC until 24 October 22:00 UTC.
        for (now in listOf("2026-10-24T22:00:00Z", "2026-10-25T21:59:59.999Z")) {
            check(
                backAtMidnight,
                now,
                "2026-10-24T22:00:00Z" to Today,
                "2026-10-24T21:59:59.999Z" to Yesterday,
                "2026-10-24T20:59:59.999Z" to Yesterday,
                "2026-10-23T21:00:00Z" to Yesterday,
                "2026-10-23T20:59:59.999Z" to On("23 Oct 2026"),
            )
        }
    }
}
