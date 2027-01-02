package io.github.vaizakhter.papertrader.chart

import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Satoshis
import io.github.vaizakhter.papertrader.price.CandleUpdate
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

private val FIRST_HOUR = Instant.parse("2026-12-31T00:00:00Z")
private const val CLOSE = 0.001

internal fun candleAt(
    hour: Int,
    open: Long = 100_00,
    close: Long = 110_00,
    low: Long = minOf(open, close),
    high: Long = maxOf(open, close),
    volume: Long = 1,
) = CandleUpdate(
    interval = "1h",
    start = FIRST_HOUR + hour.hours,
    open = Price(open),
    high = Price(high),
    low = Price(low),
    close = Price(close),
    volume = Satoshis(volume),
    trades = 1,
    finished = true,
)

internal fun hourOf(candle: CandleUpdate): Int = (candle.start - FIRST_HOUR).inWholeHours.toInt()

class ChartPlacesTest {
    // 300 points for the candles, 60 for the volume and 40 for the times (C-16).
    private val size = ChartSize(width = 100.0, height = 400.0, pixel = 0.5)

    private fun placed(
        candles: List<CandleUpdate>,
        window: ChartWindow = newestWindow(candles.size),
        live: Price? = null,
    ): ChartPlaces = checkNotNull(placeChart(candles, window, size, live))

    @Test
    fun `C-16 candles take 75 volume 15 and times 10 percent of the height`() {
        val places = placed(listOf(candleAt(0)))

        assertEquals(300.0, places.candlesBottom, CLOSE)
        assertEquals(360.0, places.volumeBottom, CLOSE)
    }

    @Test
    fun `C-17 C-19 a candle runs from open to close and from low to high with 6 percent space`() {
        val candle = candleAt(0, open = 102_00, close = 108_00, low = 100_00, high = 110_00)

        val place = placed(listOf(candle)).candles.single()

        // $10 and 6% on both sides is $11.20 on 300 points. $110 is $0.60 below the top.
        assertEquals(300 * 0.6 / 11.2, place.high, CLOSE)
        assertEquals(300 * 2.6 / 11.2, place.bodyTop, CLOSE)
        assertEquals(300 * 8.6 / 11.2, place.bodyBottom, CLOSE)
        assertEquals(300 * 10.6 / 11.2, place.low, CLOSE)
    }

    @Test
    fun `C-17 a candle rises when it closes at or above its opening price`() {
        val candles =
            listOf(
                candleAt(0, open = 100_00, close = 100_01),
                candleAt(1, open = 100_00, close = 100_00),
                candleAt(2, open = 100_00, close = 99_99),
            )

        assertEquals(listOf(true, true, false), placed(candles).candles.map { it.rises })
    }

    @Test
    fun `C-18 a body is 70 percent of its slot and at least one pixel`() {
        val two = placed(listOf(candleAt(0), candleAt(1, open = 105_00, close = 105_00)))
        val (full, flat) = two.candles

        assertEquals(35.0, full.width, CLOSE)
        assertEquals(0.5, flat.bodyBottom - flat.bodyTop, CLOSE)
        // $105 is the middle of $100 to $110, so the line is around 150.
        assertEquals(150.0, (flat.bodyTop + flat.bodyBottom) / 2, CLOSE)

        val many = (0..149).map { candleAt(it) }
        val narrow = placeChart(many, ChartWindow(0.0, 150.0), size.copy(width = 90.0), null)
        // 70% of 90 / 150 is 0.42.
        assertEquals(0.5, checkNotNull(narrow).candles.first().width, CLOSE)
    }

    @Test
    fun `C-19 the example of the spec has lines at 72000 73000 and 74000`() {
        val candle = candleAt(0, open = 71_480_00, close = 74_210_00)

        val lines = placed(listOf(candle)).lines

        assertEquals(listOf(72_000_00L, 73_000_00L, 74_000_00L), lines.map { it.price.cents })
        // $2,730 and 6% on both sides is $3,057.60, from $71,316.20 to $74,373.80.
        assertEquals(300 * 373.8 / 3_057.6, lines.last().y, CLOSE)
    }

    @Test
    fun `C-19 equal prices use a tenth of a percent as the range`() {
        val candle = candleAt(0, open = 50_000_00, close = 50_000_00)

        val places = placed(listOf(candle))

        // $50 around $50,000 and 6% on both sides is $49,972 to $50,028. Steps of $5 give 11 lines.
        assertEquals(
            listOf(49_980_00L, 49_990_00L, 50_000_00L, 50_010_00L, 50_020_00L),
            places.lines.map { it.price.cents },
        )
        assertEquals(150.0, places.lines[2].y, CLOSE)
    }

    @Test
    fun `C-19 every range has 2 to 5 round lines with the smallest step that fits`() {
        val rounds = generateSequence(1L) { it * 10 }.take(9).flatMap { listOf(it, 2 * it, 5 * it) }
        var range = 10L
        while (range < 90_000_00) {
            val low = 10_000_00 + range % 977
            val lines = placed(listOf(candleAt(0, open = low, close = low + range))).lines
            val prices = lines.map { it.price.cents }
            val step = prices[1] - prices[0]
            val bottom = low - range * 0.06
            val top = low + range * 1.06

            assertTrue(prices.size in 2..5, "$range gives $prices")
            assertTrue(step in rounds, "$range gives $prices")
            assertTrue(prices.all { it % step == 0L && it >= bottom && it <= top }, "$range")
            val smaller = rounds.filter { it < step }.maxOrNull()
            if (smaller != null) {
                assertTrue(linesOf(smaller, bottom, top) > 5, "$range could use $smaller")
            }
            range += range / 7 + 1
        }
    }

    private fun linesOf(
        step: Long,
        bottom: Double,
        top: Double,
    ): Int = (floor(top / step) - ceil(bottom / step)).toInt() + 1

    @Test
    fun `C-20 the live price line stays at the nearest edge`() {
        val candles = listOf(candleAt(0))

        assertEquals(150.0, placed(candles, live = Price(105_00)).livePrice)
        assertEquals(0.0, placed(candles, live = Price(200_00)).livePrice)
        assertEquals(300.0, placed(candles, live = Price(1_00)).livePrice)
        assertNull(placed(candles).livePrice)
    }

    @Test
    fun `C-21 volume is scaled to the largest on screen`() {
        // 80 BTC, 20 BTC and none.
        val volumes = listOf(80_00000000, 20_00000000, 0)
        val candles = volumes.mapIndexed { hour, volume -> candleAt(hour, volume = volume) }

        assertEquals(listOf(300.0, 345.0, 360.0), placed(candles).candles.map { it.volumeTop })
        assertEquals(360.0, placed(listOf(candleAt(0, volume = 0))).candles.single().volumeTop)
    }

    @Test
    fun `C-19 C-21 C-31 candles beside the screen are placed but do not change the scale`() {
        val candles =
            (0..299).map { hour ->
                if (hour == 99 || hour == 150) {
                    candleAt(hour, open = 1_00, close = 999_00, volume = 1_000)
                } else {
                    candleAt(hour, volume = 10)
                }
            }

        val places = placed(candles, ChartWindow(first = 100.0, zoom = 50.0))

        assertEquals(54, places.candles.size)
        assertEquals(300.0, places.candles[2].volumeTop, CLOSE)
        assertEquals(300 * 0.6 / 11.2, places.candles[2].high, CLOSE)
        // Slots of 2 points: candle 98 is 1.5 slots left of the edge.
        assertEquals(-3.0, places.candles.first().x, CLOSE)
        assertEquals(103.0, places.candles.last().x, CLOSE)
    }

    @Test
    fun `C-31 a candle cut by the edge is on screen`() {
        val candles = (0..299).map { hour -> candleAt(hour, volume = if (hour == 100) 20 else 10) }

        val places = placed(candles, ChartWindow(first = 100.5, zoom = 50.0))

        // 100 to 150 are on screen, and 98 to 152 are placed.
        assertEquals(55, places.candles.size)
        assertEquals(300.0, places.candles[2].volumeTop, CLOSE)
        assertEquals(330.0, places.candles[3].volumeTop, CLOSE)
    }

    @Test
    fun `C-23 candles on both sides of a gap are side by side`() {
        val candles = listOf(candleAt(0), candleAt(1), candleAt(9), candleAt(10))

        assertEquals(listOf(12.5, 37.5, 62.5, 87.5), placed(candles).candles.map { it.x })
    }

    @Test
    fun `C-26 C-42 a view past the end of a shorter list shows its newest candles`() {
        val candles = (0..299).map { candleAt(it) }

        val expected = placed(candles, newestWindow(300))

        assertEquals(expected, placed(candles, ChartWindow(first = 270.0, zoom = 50.0)))
        assertEquals(expected, placed(candles, ChartWindow(first = 550.0, zoom = 50.0)))
    }

    @Test
    fun `C-31 no candles place nothing`() {
        assertNull(placeChart(emptyList(), newestWindow(0), size, Price(100_00)))
        assertFalse(newestWindow(0).showsNewest(0))
    }
}
