package io.github.vaizakhter.papertrader.money

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** Expected texts: by hand from F-96, as UTC plus the offset of the region. */
class TimeTextTest {
    private val clock12 = unitedStates.copy(offsetAt = { 0.hours })
    private val clock24 = clock12.copy(clock24 = true)

    @Test
    fun `F-96 the time of each row in the table`() {
        // "Region examples". Hand: 19:32 UTC at -5:00, 13:32 at +1:00 and 09:02 at +5:30.
        assertEquals("2:32 PM", timeText(Instant.parse("2026-12-31T19:32:00Z"), unitedStates))
        assertEquals("14:32", timeText(Instant.parse("2026-12-31T13:32:00Z"), germany))
        assertEquals("2:32 PM", timeText(Instant.parse("2026-12-31T09:02:00Z"), india))
    }

    @Test
    fun `F-96 the clock setting of the phone wins over the region`() {
        val at = Instant.parse("2026-12-31T19:32:00Z")

        assertEquals("14:32", timeText(at, unitedStates.copy(clock24 = true)))
        assertEquals("8:32 PM", timeText(at, germany.copy(clock24 = false)))
    }

    @Test
    fun `F-96 every hour on the 24-hour clock`() {
        val expected =
            listOf("00:05", "01:05", "02:05", "03:05", "04:05", "05:05", "06:05", "07:05") +
                listOf("08:05", "09:05", "10:05", "11:05", "12:05", "13:05", "14:05", "15:05") +
                listOf("16:05", "17:05", "18:05", "19:05", "20:05", "21:05", "22:05", "23:05")

        assertEquals(expected, everyHour(clock24))
    }

    @Test
    fun `F-96 every hour on the 12-hour clock`() {
        val expected =
            listOf("12:05 AM", "1:05 AM", "2:05 AM", "3:05 AM", "4:05 AM", "5:05 AM") +
                listOf("6:05 AM", "7:05 AM", "8:05 AM", "9:05 AM", "10:05 AM", "11:05 AM") +
                listOf("12:05 PM", "1:05 PM", "2:05 PM", "3:05 PM", "4:05 PM", "5:05 PM") +
                listOf("6:05 PM", "7:05 PM", "8:05 PM", "9:05 PM", "10:05 PM", "11:05 PM")

        assertEquals(expected, everyHour(clock12))
    }

    // "14:32:08" and "2:32:08 PM" are from the design and the receipt in "Order ticket layout".
    @Test
    fun `F-96 the time with seconds on both clocks`() {
        val afternoon = Instant.parse("2026-12-31T14:32:08Z")
        val morning = Instant.parse("2026-12-31T09:05:00Z")

        assertEquals("14:32:08", timeWithSecondsText(afternoon, clock24))
        assertEquals("2:32:08 PM", timeWithSecondsText(afternoon, clock12))
        assertEquals("09:05:00", timeWithSecondsText(morning, clock24))
        assertEquals("9:05:00 AM", timeWithSecondsText(morning, clock12))
    }

    @Test
    fun `F-96 the time with seconds around midnight and noon`() {
        val midnight = Instant.parse("2026-12-31T00:00:00Z")
        val noon = Instant.parse("2026-12-31T12:00:00Z")
        val last = Instant.parse("2026-12-31T23:59:59.999Z")

        assertEquals("00:00:00", timeWithSecondsText(midnight, clock24))
        assertEquals("12:00:00 AM", timeWithSecondsText(midnight, clock12))
        assertEquals("12:00:00", timeWithSecondsText(noon, clock24))
        assertEquals("12:00:00 PM", timeWithSecondsText(noon, clock12))
        assertEquals("23:59:59", timeWithSecondsText(last, clock24))
        assertEquals("11:59:59 PM", timeWithSecondsText(last, clock12))
    }

    @Test
    fun `F-96 the time with seconds uses the time zone of that moment`() {
        // Hand: +5:30 in India, and in Germany +2:00 until 01:00 UTC, then +1:00.
        val summer = Instant.parse("2026-10-25T00:59:59Z")
        val winter = Instant.parse("2026-10-25T01:00:00Z")

        assertEquals("6:29:59 AM", timeWithSecondsText(summer, india))
        assertEquals("02:59:59", timeWithSecondsText(summer, germany))
        assertEquals("02:00:00", timeWithSecondsText(winter, germany))
    }

    @Test
    fun `F-96 midnight and noon exactly`() {
        val midnight = Instant.parse("2026-12-31T00:00:00Z")
        val noon = Instant.parse("2026-12-31T12:00:00Z")

        assertEquals("00:00", timeText(midnight, clock24))
        assertEquals("12:00 AM", timeText(midnight, clock12))
        assertEquals("12:00", timeText(noon, clock24))
        assertEquals("12:00 PM", timeText(noon, clock12))
    }

    @Test
    fun `F-96 the last moment before midnight is still the old minute and day`() {
        val at = Instant.parse("2026-12-31T23:59:59.999Z")

        assertEquals("23:59", timeText(at, clock24))
        assertEquals("11:59 PM", timeText(at, clock12))
        assertEquals("31 Dec 2026", dateText(at, clock24))
    }

    @Test
    fun `F-96 a time zone behind UTC can show the day before`() {
        val at = Instant.parse("2027-01-01T04:59:00Z")

        assertEquals("11:59 PM", timeText(at, unitedStates))
        assertEquals("31 Dec 2026", dateText(at, unitedStates))
    }

    @Test
    fun `F-96 a time zone ahead of UTC can show the day after`() {
        assertEquals("30 Dec 2026", dateText(Instant.parse("2026-12-30T18:29:00Z"), india))
        assertEquals("31 Dec 2026", dateText(Instant.parse("2026-12-30T18:30:00Z"), india))
        assertEquals("12:00 AM", timeText(Instant.parse("2026-12-30T18:30:00Z"), india))
    }

    @Test
    fun `F-96 the time zone is asked for the moment that is shown`() {
        // Hand: +2:00 until 01:00 UTC, then +1:00.
        assertEquals("02:59", timeText(Instant.parse("2026-10-25T00:59:00Z"), germany))
        assertEquals("02:00", timeText(Instant.parse("2026-10-25T01:00:00Z"), germany))
        // Hand: 22:30 UTC is 00:30 in summer and 23:30 in winter.
        assertEquals("16 Jul 2026", dateText(Instant.parse("2026-07-15T22:30:00Z"), germany))
        assertEquals("15 Dec 2026", dateText(Instant.parse("2026-12-15T22:30:00Z"), germany))
    }

    @Test
    fun `F-96 every month has its short English name`() {
        val months =
            listOf("01", "02", "03", "04", "05", "06", "07", "08", "09", "10", "11", "12")
        val expected =
            listOf("15 Jan 2026", "15 Feb 2026", "15 Mar 2026", "15 Apr 2026") +
                listOf("15 May 2026", "15 Jun 2026", "15 Jul 2026", "15 Aug 2026") +
                listOf("15 Sep 2026", "15 Oct 2026", "15 Nov 2026", "15 Dec 2026")

        val shown = months.map { dateText(Instant.parse("2026-$it-15T12:00:00Z"), clock24) }

        assertEquals(expected, shown)
    }

    @Test
    fun `F-96 a date looks the same in every region`() {
        val at = Instant.parse("2026-12-31T12:00:00Z")

        assertEquals(allRegions.map { "31 Dec 2026" }, allRegions.map { dateText(at, it) })
    }

    @Test
    fun `F-96 the first days of a month have no 0 in front`() {
        assertEquals("1 Jan 2027", dateText(Instant.parse("2027-01-01T12:00:00Z"), clock24))
        assertEquals("9 Jan 2027", dateText(Instant.parse("2027-01-09T12:00:00Z"), clock24))
        assertEquals("10 Jan 2027", dateText(Instant.parse("2027-01-10T12:00:00Z"), clock24))
    }

    @Test
    fun `F-96 the last day of February follows the leap years`() {
        // Source: the calendar. 2000 and 2028 are leap years, 2027 and 2100 are not.
        val behind = clock24.copy(offsetAt = { (-30).minutes })

        assertEquals("29 Feb 2000", dateText(Instant.parse("2000-03-01T00:29:00Z"), behind))
        assertEquals("28 Feb 2027", dateText(Instant.parse("2027-03-01T00:29:00Z"), behind))
        assertEquals("29 Feb 2028", dateText(Instant.parse("2028-03-01T00:29:00Z"), behind))
        assertEquals("28 Feb 2100", dateText(Instant.parse("2100-03-01T00:29:00Z"), behind))
    }

    private fun everyHour(region: Region): List<String> {
        val midnight = Instant.parse("2026-12-31T00:05:00Z")
        return (0..23).map { timeText(midnight + it.hours, region) }
    }
}
