package io.github.vaizakhter.papertrader.chart

import io.github.vaizakhter.papertrader.money.DOLLAR_SIGN
import io.github.vaizakhter.papertrader.money.Region
import io.github.vaizakhter.papertrader.money.dateText
import io.github.vaizakhter.papertrader.money.priceText
import io.github.vaizakhter.papertrader.money.timeText
import kotlin.math.abs
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

private const val MOST_STEPS = 5
private const val CENTS_PER_DOLLAR = 100

private const val HOURS_IN_A_DAY = 24
private const val MONTHS_IN_A_YEAR = 12
private val LONGEST_MONTH = 31.days

// From here, steps of 31 days reach every month once, on a day with two digits.
private val SAMPLE_START = Instant.parse("2027-01-12T00:00:00Z")

private val STEPS =
    listOf(5, 10, 15, 30).map { it.minutes } +
        listOf(1, 2, 3, 6, 12).map { it.hours } +
        listOf(1, 2, 5, 10, 20, 50).map { it.days }

data class LabelWidths(
    val time: Double,
    val date: Double,
)

/** Together they have the widest time and date of this region. */
data class LabelSamples(
    val times: List<String>,
    val dates: List<String>,
)

data class TimeLabel(
    val text: String,
    val x: Double,
)

fun labelSamples(region: Region): LabelSamples =
    LabelSamples(
        times = (0..<HOURS_IN_A_DAY).map { timeText(SAMPLE_START + it.hours, region) },
        dates = (0..<MONTHS_IN_A_YEAR).map { dateText(SAMPLE_START + LONGEST_MONTH * it, region) },
    )

fun ChartView.timeLabels(
    size: ChartSize,
    widths: LabelWidths,
    region: Region,
): List<TimeLabel> {
    val interval = candles.firstOrNull()?.interval ?: return emptyList()
    val zone = if (interval == DAY_INTERVAL) region.copy(offsetAt = { Duration.ZERO }) else region
    val (dates, times) =
        roundTimes(size, widths, zone)
            .filter { it.x in it.width / 2..size.width - it.width / 2 }
            .partition { it.isNewDay }
    return (dates + times)
        .fold(emptyList<Place>()) { kept, next ->
            if (kept.any { it.touches(next) }) kept else kept + next
        }.sortedBy { it.x }
        .map { TimeLabel(if (it.isNewDay) dateText(it.at, zone) else timeText(it.at, zone), it.x) }
}

fun ChartPlaces.priceTexts(region: Region): List<String> {
    val hasCents = lines[1].price.cents - lines[0].price.cents < CENTS_PER_DOLLAR
    return lines.map {
        if (hasCents) {
            priceText(it.price, region).removePrefix(DOLLAR_SIGN)
        } else {
            withoutCents(it.price, region)
        }
    }
}

private class Place(
    val at: Instant,
    val isNewDay: Boolean,
    val x: Double,
    val width: Double,
) {
    fun touches(other: Place): Boolean = abs(x - other.x) < (width + other.width) / 2
}

private fun ChartView.roundTimes(
    size: ChartSize,
    widths: LabelWidths,
    zone: Region,
): List<Place> {
    val shown = window.shown(candles.size)
    val slot = size.width / shown
    val step =
        labelStep(slot / LENGTHS.getValue(candles.first().interval).inWholeMinutes, size, widths)
    val onScreen =
        maxOf(window.first.toInt(), 1)..minOf((window.first + shown).toInt(), candles.lastIndex)
    return onScreen.mapNotNull { index ->
        val at = candles[index].start
        val before = candles[index - 1].start
        if (zone.stepsUntil(at, step) == zone.stepsUntil(before, step)) return@mapNotNull null
        val isNewDay = zone.stepsUntil(at, 1.days) > zone.stepsUntil(before, 1.days)
        Place(
            at = at,
            isNewDay = isNewDay,
            x = (index + 0.5 - window.first) * slot,
            width = if (isNewDay) widths.date else widths.time,
        )
    }
}

private fun labelStep(
    pointsPerMinute: Double,
    size: ChartSize,
    widths: LabelWidths,
): Duration =
    STEPS.firstOrNull { step ->
        val points = step.inWholeMinutes * pointsPerMinute
        points * MOST_STEPS >= size.width &&
            points >= if (step < 1.days) widths.time else widths.date
    } ?: STEPS.last()

private fun Region.stepsUntil(
    at: Instant,
    step: Duration,
): Long = (at + offsetAt(at)).toEpochMilliseconds().floorDiv(step.inWholeMilliseconds)
