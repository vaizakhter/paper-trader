package io.github.vaizakhter.papertrader.chart

import io.github.vaizakhter.papertrader.price.CandleUpdate
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val EXACT = 1e-9

class ChartWindowTest {
    private val start = newestWindow(total = 300)

    private fun hours(range: IntRange): List<CandleUpdate> = range.map { candleAt(it) }

    @Test
    fun `C-30 a chart starts with the newest 50 candles`() {
        assertEquals(ChartWindow(first = 250.0, zoom = 50.0), start)
        assertEquals(50.0, start.shown(300))
    }

    @Test
    fun `C-25 a pinch keeps the candle between the fingers in place`() {
        val window = ChartWindow(first = 100.0, zoom = 60.0)

        // A quarter of 60 is 15, so the fingers are at candle 115. Twice as large shows 30,
        // and a quarter of 30 is 7.5.
        assertEquals(
            ChartWindow(first = 107.5, zoom = 30.0),
            window.zoomed(by = 2.0, at = 0.25, total = 300),
        )
    }

    @Test
    fun `C-25 zoom stops at 20 and at 150 candles`() {
        val window = ChartWindow(first = 100.0, zoom = 60.0)

        assertEquals(20.0, window.zoomed(by = 3.0, at = 0.5, total = 300).zoom)
        assertEquals(20.0, window.zoomed(by = 3.1, at = 0.5, total = 300).zoom)
        assertEquals(150.0, window.zoomed(by = 0.4, at = 0.5, total = 300).zoom)
        assertEquals(150.0, window.zoomed(by = 0.39, at = 0.5, total = 300).zoom)
    }

    @Test
    fun `C-25 with fewer candles than the zoom all of them show`() {
        val window = newestWindow(total = 12)

        assertEquals(ChartWindow(first = 0.0, zoom = 50.0), window)
        assertEquals(12.0, window.shown(12))
        assertEquals(12.0, window.zoomed(by = 9.0, at = 0.5, total = 12).shown(12))
    }

    @Test
    fun `C-26 a swipe moves the candles and stops at both ends`() {
        assertEquals(240.0, start.moved(by = -10.0, total = 300).first)
        assertEquals(0.0, start.moved(by = -251.0, total = 300).first)
        assertEquals(250.0, start.moved(by = 1.0, total = 300).first)
    }

    @Test
    fun `C-28 the newest candle is off screen only when no part of it shows`() {
        assertTrue(start.showsNewest(300))
        assertTrue(ChartWindow(first = 249.01, zoom = 50.0).showsNewest(300))
        assertFalse(ChartWindow(first = 249.0, zoom = 50.0).showsNewest(300))
    }

    @Test
    fun `C-29 a chart at the newest candle follows a new one`() {
        val before = hours(0..99)
        val window = newestWindow(before.size)

        val after = window.afterChange(before, hours(0..100))

        assertEquals(51.0, after.first)
    }

    @Test
    fun `C-25 C-29 following new candles keeps the zoom`() {
        val window = ChartWindow(first = 200.0, zoom = 100.0)

        assertEquals(
            ChartWindow(first = 201.0, zoom = 100.0),
            window.afterChange(hours(0..299), hours(0..300)),
        )
        assertEquals(
            ChartWindow(first = 205.0, zoom = 100.0),
            window.afterChange(hours(0..299), hours(0..304)),
        )
    }

    @Test
    fun `C-25 a pinch starts from the candles on screen when fewer are loaded than the zoom`() {
        val zoomed = newestWindow(total = 30).zoomed(by = 1.25, at = 0.5, total = 30)

        assertEquals(ChartWindow(first = 3.0, zoom = 24.0), zoomed)
    }

    @Test
    fun `C-29 a change of the running candle does not move a view scrolled by half a candle`() {
        val candles = hours(0..99)
        val window = ChartWindow(first = 49.5, zoom = 50.0)

        assertEquals(window, window.afterChange(candles, hours(0..99)))
    }

    @Test
    fun `C-29 C-42 a view scrolled back keeps its candle when both ends grow`() {
        val before = hours(1_000..1_299)
        val window = ChartWindow(first = 100.25, zoom = 40.0)

        val after = window.afterChange(before, hours(0..1_301))

        assertEquals(1_100.25, after.first)
        assertEquals(40.0, after.zoom)
    }

    @Test
    fun `C-42 a view goes to the newest candle when its candles were dropped`() {
        val before = hours(0..299)
        val window = ChartWindow(first = 10.0, zoom = 40.0)

        val after = window.afterChange(before, hours(600..899))

        assertEquals(ChartWindow(first = 260.0, zoom = 40.0), after)
    }

    @Test
    fun `C-29 the first candles show from the newest one`() {
        val after = newestWindow(total = 0).afterChange(emptyList(), hours(0..299))

        assertEquals(start, after)
        assertEquals(0.0, after.afterChange(hours(0..299), emptyList()).first)
    }

    @Test
    fun `C-55 a glide loses its speed at the scrolling rate of iOS`() {
        // The sum of 0.998^t over time: (0.998^t - 1) / ln(0.998). Worked out with Python.
        assertEquals(0.0, glideDistance(speed = 1.0, after = Duration.ZERO), EXACT)
        assertEquals(432.0351, glideDistance(speed = 1.0, after = 1.seconds), 0.001)
        assertEquals(-216.0176, glideDistance(speed = -0.5, after = 1.seconds), 0.001)
        assertEquals(499.4998, glideDistance(speed = 1.0, after = 60.seconds), 0.001)
    }

    @Test
    fun `C-25 C-26 C-29 random touches and new data keep every rule of the view`() {
        val seed = Random.nextInt()
        val random = Random(seed)
        repeat(200) {
            var candles = hours(5_000..5_000 + random.nextInt(0, 400))
            var window = newestWindow(candles.size)
            repeat(100) { step ->
                val at = "Seed $seed step $step"
                when (random.nextInt(5)) {
                    0 -> {
                        val fingers = random.nextDouble()
                        val under = window.first + fingers * window.shown(candles.size)
                        val zoomed =
                            window.zoomed(random.nextDouble(0.3, 3.0), fingers, candles.size)
                        val first = under - fingers * zoomed.shown(candles.size)
                        val end = candles.size - zoomed.shown(candles.size)
                        assertEquals(first.coerceIn(0.0, end), zoomed.first, 1e-6, at)
                        window = zoomed
                    }

                    1 -> {
                        window = window.moved(random.nextDouble(-90.0, 90.0), candles.size)
                    }

                    2 -> {
                        val speed = random.nextDouble(-0.2, 0.2)
                        val time = random.nextInt(0, 3_000).milliseconds
                        window = window.moved(glideDistance(speed, time), candles.size)
                    }

                    else -> {
                        val older = random.nextInt(0, 60)
                        val newer = random.nextInt(0, 2)
                        val from = hourOf(candles.first()) - older
                        val grown = hours(from..hourOf(candles.last()) + newer)
                        val followed = window.showsNewest(candles.size) && newer > 0
                        val next = window.afterChange(candles, grown)
                        val expected =
                            if (followed) {
                                grown.size - next.shown(grown.size)
                            } else {
                                (window.first + older)
                                    .coerceAtMost(grown.size - next.shown(grown.size))
                            }
                        assertEquals(expected, next.first, 1e-6, at)
                        candles = grown
                        window = next
                    }
                }
                val shown = window.shown(candles.size)
                assertTrue(window.zoom in 20.0..150.0, at)
                assertTrue(shown == candles.size.toDouble() || shown in 20.0..150.0, at)
                assertTrue(window.first >= 0, at)
                assertTrue(window.first + shown <= candles.size + EXACT, at)
            }
        }
    }
}
