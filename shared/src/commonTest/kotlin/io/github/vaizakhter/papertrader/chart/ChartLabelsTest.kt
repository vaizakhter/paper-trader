package io.github.vaizakhter.papertrader.chart

import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Region
import io.github.vaizakhter.papertrader.money.germany
import io.github.vaizakhter.papertrader.money.unitedStates
import io.github.vaizakhter.papertrader.price.CandleUpdate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class ChartLabelsTest {
    private val size = ChartSize(width = 320.0, height = 400.0, pixel = 0.5)
    private val widths = LabelWidths(time = 40.0, date = 80.0)
    private val utc = germany.copy(offsetAt = { Duration.ZERO })

    private fun candles(
        from: String,
        count: Int,
        interval: String,
        step: Duration,
    ): List<CandleUpdate> =
        (0 until count).map {
            candleAt(0).copy(start = Instant.parse(from) + step * it, interval = interval)
        }

    private fun labels(
        candles: List<CandleUpdate>,
        zoom: Double = 50.0,
        region: Region = utc,
        size: ChartSize = this.size,
        widths: LabelWidths = this.widths,
    ): List<TimeLabel> =
        newestView(candles)
            .let { it.copy(window = newestWindow(candles.size, zoom)) }
            .timeLabels(size, widths, region)

    private fun List<TimeLabel>.texts() = map { it.text }

    @Test
    fun `C-22 fifty candles of 15 minutes have a label every 3 hours`() {
        val labels = labels(candles("2026-12-31T05:00:00Z", 50, "15m", 15.minutes))

        assertEquals(listOf("06:00", "09:00", "12:00", "15:00"), labels.texts())
        // 06:00 is the fifth candle: 4.5 slots of 6.4 points.
        assertEquals(28.8, labels.first().x, 1e-9)
        assertEquals(12 * 6.4, labels[1].x - labels[0].x, 1e-9)
    }

    @Test
    fun `C-22 the date shows where the day changes and times that touch it are left out`() {
        val night = candles("2026-12-31T17:00:00Z", 50, "15m", 15.minutes)

        assertEquals(listOf("18:00", "21:00", "1 Jan 2027", "03:00"), labels(night).texts())
        assertEquals(
            listOf("1 Jan 2027"),
            labels(night, widths = LabelWidths(time = 76.0, date = 80.0)).texts(),
        )
    }

    @Test
    fun `C-22 labels follow the time zone of the phone`() {
        val zone = utc.copy(offsetAt = { 5.hours + 30.minutes })
        val labels = labels(candles("2026-12-31T05:00:00Z", 50, "15m", 15.minutes), region = zone)

        assertEquals(listOf("12:00", "15:00", "18:00", "21:00"), labels.texts())
    }

    @Test
    fun `C-22 the next candle has the label when none starts at the round time`() {
        val zone = utc.copy(offsetAt = { 5.hours + 30.minutes })
        val labels =
            labels(candles("2026-12-31T00:00:00Z", 20, "1h", 1.hours), zoom = 20.0, region = zone)

        assertEquals(listOf("06:30", "12:30", "18:30"), labels.texts())
    }

    // 25 October 2026 in Germany: the clock goes from 03:00 back to 02:00 at 01:00 UTC.
    @Test
    fun `C-22 a clock that goes back shows the repeated hour again`() {
        val night = candles("2026-10-25T00:10:00Z", 150, "1m", 1.minutes)

        assertEquals(
            listOf("02:30", "02:00", "02:30", "03:00", "03:30"),
            labels(night, zoom = 150.0, region = germany).texts(),
        )
    }

    @Test
    fun `C-22 the step is the smallest that fits five times and has room`() {
        val quarters = candles("2026-12-31T00:00:00Z", 20, "15m", 15.minutes)
        assertEquals(listOf("01:00", "02:00", "03:00", "04:00"), labels(quarters, 20.0).texts())
        assertEquals(
            listOf("02:00", "04:00"),
            labels(quarters, 20.0, widths = LabelWidths(70.0, 80.0)).texts(),
        )

        val many = candles("2026-12-31T01:30:00Z", 150, "15m", 15.minutes)
        assertEquals(listOf("12:00", "1 Jan 2027", "12:00"), labels(many, 150.0).texts())
    }

    @Test
    fun `C-22 a chart of minutes has labels at every zoom`() {
        val minutes = candles("2026-12-31T10:02:00Z", 50, "1m", 1.minutes)

        assertEquals(listOf("10:35", "10:40", "10:45", "10:50"), labels(minutes, 20.0).texts())
        assertEquals(listOf("10:10", "10:20", "10:30", "10:40"), labels(minutes).texts())
    }

    @Test
    fun `C-22 a day chart shows UTC dates in every time zone`() {
        val days = candles("2027-01-01T00:00:00Z", 20, "1d", 1.days)
        val zone = utc.copy(offsetAt = { (-5).hours })

        val labels = labels(days, zoom = 20.0, region = zone, size = size.copy(width = 600.0))

        assertEquals(
            listOf("2 Jan 2027", "7 Jan 2027", "12 Jan 2027", "17 Jan 2027"),
            labels.texts(),
        )
        // 2 January is the second candle: 1.5 slots of 30 points.
        assertEquals(45.0, labels.first().x, 1e-9)
    }

    @Test
    fun `C-22 dates get a larger step when they have no room`() {
        val days = candles("2027-01-01T00:00:00Z", 50, "1d", 1.days)

        val close = labels(days, widths = LabelWidths(40.0, 60.0))
        val wide = labels(days, widths = LabelWidths(40.0, 100.0))

        assertEquals(10 * 6.4, close[1].x - close[0].x, 1e-9)
        assertEquals(listOf("22 Jan 2027", "11 Feb 2027"), wide.texts())
    }

    @Test
    fun `C-22 labels never touch each other or the sides at any place and zoom`() {
        val gap = candles("2026-12-30T00:00:00Z", 90, "15m", 15.minutes)
        val after = candles("2027-01-02T03:15:00Z", 210, "15m", 15.minutes)
        val all = gap + after
        for (zoom in 20..150) {
            for (first in 0..(300 - zoom) step 7) {
                val view = newestView(all).copy(window = ChartWindow(first + 0.3, zoom.toDouble()))
                val labels = view.timeLabels(size, widths, utc)
                val sides =
                    labels.map {
                        val half = (if (' ' in it.text) widths.date else widths.time) / 2
                        it.x - half to it.x + half
                    }
                assertTrue(sides.all { it.first >= 0 && it.second <= size.width })
                assertTrue(
                    sides.zipWithNext().all { (a, b) ->
                        a.second <= b.first
                    },
                    "$first $zoom",
                )
                assertTrue(labels.size in 1..6, "$first $zoom $labels")
            }
        }
    }

    @Test
    fun `C-22 a chart without candles has no labels`() {
        assertEquals(emptyList(), labels(emptyList()))
    }

    private fun priceTexts(
        low: Long,
        high: Long,
        region: Region = utc,
    ): List<String> {
        val candle = candleAt(0, open = low, high = high, low = low, close = high)
        val places = placeChart(listOf(candle), newestWindow(1), size, Price(low))
        return checkNotNull(places).priceTexts(region)
    }

    @Test
    fun `C-19 price labels show cents only when the step is under one dollar`() {
        assertEquals(listOf("72.000", "73.000", "74.000"), priceTexts(71_480_00, 74_210_00))
        assertEquals(listOf("71.480,50", "71.481,00"), priceTexts(71_480_10, 71_481_30))
        assertEquals(listOf("71.481", "71.482", "71.483"), priceTexts(71_480_50, 71_483_20))
    }

    // A label has a digit in every place, a month and, on a 12-hour clock, AM or PM.
    @Test
    fun `C-22 the samples to measure have every month and both halves of the day`() {
        val zone = unitedStates.copy(offsetAt = { 5.hours + 30.minutes })

        val samples = labelSamples(zone)

        assertEquals(
            12,
            samples.dates
                .map { it.split(" ")[1] }
                .toSet()
                .size,
        )
        assertTrue(samples.dates.all { it.split(" ")[0].length == 2 })
        for (half in listOf("AM", "PM")) {
            assertTrue(samples.times.any { it.endsWith(half) && it.indexOf(':') == 2 })
        }
    }
}
