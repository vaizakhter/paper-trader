package io.github.vaizakhter.papertrader.money

import kotlin.time.Instant

private val MONTHS =
    listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

fun timeText(
    at: Instant,
    region: Region,
): String = onClock(localTime(at, region).substringBeforeLast(':'), region)

fun timeWithSecondsText(
    at: Instant,
    region: Region,
): String = onClock(localTime(at, region), region)

fun dateText(
    at: Instant,
    region: Region,
): String {
    val year = localIso(at, region).substringBefore('-')
    return "${dayText(at, region)} $year"
}

fun dayText(
    at: Instant,
    region: Region,
): String {
    val (_, month, day) = localIso(at, region).substringBefore('T').split('-')
    return "${day.toInt()} ${MONTHS[month.toInt() - 1]}"
}

private fun onClock(
    time24: String,
    region: Region,
): String {
    if (region.clock24) return time24
    val hour = time24.substringBefore(':').toInt()
    val hour12 = if (hour % 12 == 0) 12 else hour % 12
    val half = if (hour < 12) "AM" else "PM"
    return "$hour12:${time24.substringAfter(':')} $half"
}

private fun localTime(
    at: Instant,
    region: Region,
): String = localIso(at, region).substringAfter('T').take("14:32:08".length)

// Kotlin's standard library has no calendar. Only the ISO text of an Instant has the date in it.
private fun localIso(
    at: Instant,
    region: Region,
): String = (at + region.offsetAt(at)).toString()
