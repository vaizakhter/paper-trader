package io.github.vaizakhter.papertrader.chart

import io.github.vaizakhter.papertrader.price.CandleUpdate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val CLOSE = 1e-9

internal fun candlesOf(hours: IntRange): List<CandleUpdate> = hours.map { candleAt(it) }

internal fun dragged(
    right: Double,
    down: Double = 0.0,
    edge: Double = 50.0,
) = TouchEvent.Dragged(startFromScreenEdge = edge, x = 50 + right, right = right, down = down)

class ChartTouchTest {
    // 50 candles on 100 points: a candle is 2 points wide, and a pixel is a quarter of a candle.
    private val size = ChartSize(width = 100.0, height = 400.0, pixel = 0.5)
    private val newest = newestView(candlesOf(0..299))
    private val newestStart = newest.candles.last().start
    private val scrolledBack =
        newest.copy(window = ChartWindow(first = 100.0, zoom = 50.0), showsLatestButton = true)
    private val down = TouchEvent.Touched(onChart = true)
    private val up = TouchEvent.Lifted(pointsPerSecond = 0.0)

    private fun ChartView.after(vararg events: TouchEvent): ChartView =
        events.fold(this) { view, event -> nextView(view, event, size) }

    private fun grownTo(range: IntRange) = TouchEvent.CandlesChanged(candlesOf(range))

    @Test
    fun `C-40 the first 10 points decide where a drag goes`() {
        assertEquals(ChartTouch.Idle, newest.after(dragged(right = 9.99)).touch)
        assertIs<ChartTouch.Scrolling>(newest.after(dragged(right = 10.0)).touch)
        assertIs<ChartTouch.Scrolling>(newest.after(dragged(right = -8.0, down = 7.0)).touch)
        assertEquals(ChartTouch.Ignored, newest.after(dragged(right = 7.0, down = -8.0)).touch)
    }

    @Test
    fun `C-40 a sideways drag that turns down keeps moving the candles`() {
        val view = scrolledBack.after(dragged(10.0), dragged(right = 30.0, down = 90.0))

        // 20 points to the right show 10 older candles.
        assertEquals(90.0, view.window.first)
    }

    @Test
    fun `C-40 a drag that starts downwards never moves the candles until the finger lifts`() {
        val down = scrolledBack.after(dragged(0.0, down = 10.0), dragged(90.0, down = 10.0))

        assertEquals(scrolledBack.window, down.window)
        assertEquals(ChartTouch.Ignored, down.after(TouchEvent.Held(5.0)).touch)
        val lifted = down.after(TouchEvent.Lifted(900.0))
        assertEquals(scrolledBack, lifted)
        assertIs<ChartTouch.Scrolling>(lifted.after(dragged(10.0)).touch)
    }

    @Test
    fun `C-40 a drag from the left edge of the screen belongs to the Back swipe`() {
        assertEquals(ChartTouch.Ignored, newest.after(dragged(60.0, edge = 20.0)).touch)
        assertIs<ChartTouch.Scrolling>(newest.after(dragged(60.0, edge = 20.1)).touch)
    }

    @Test
    fun `C-26 C-28 a swipe stops at both ends and turns back at once`() {
        val oldest = scrolledBack.after(dragged(10.0), dragged(900.0))
        assertEquals(0.0, oldest.window.first)
        assertEquals(1.0, oldest.after(dragged(898.0)).window.first)
        assertTrue(oldest.showsLatestButton)

        val end = scrolledBack.after(dragged(-10.0), dragged(-900.0))
        assertEquals(250.0, end.window.first)
        assertFalse(end.showsLatestButton)
    }

    @Test
    fun `C-26 the oldest candle on screen is the one at the left edge`() {
        val view = scrolledBack.copy(window = ChartWindow(first = 100.9, zoom = 50.0))

        assertEquals(candleAt(100).start, view.oldestOnScreen)
        assertNull(newestView(emptyList()).oldestOnScreen)
    }

    @Test
    fun `C-28 Latest shows the newest candle at the same zoom and ends a glide`() {
        val zoomed = scrolledBack.copy(window = ChartWindow(first = 100.0, zoom = 80.0))
        val gliding = zoomed.after(dragged(10.0), TouchEvent.Lifted(500.0))

        val view = gliding.after(TouchEvent.Latest)

        assertEquals(ChartView(newest.candles, ChartWindow(220.0, 80.0), ChartTouch.Idle), view)
        assertFalse(newestView(emptyList()).showsLatestButton)
    }

    @Test
    fun `C-28 Latest appears only after the finger that moved the newest candle away lifts`() {
        val swiped = newest.after(down, dragged(10.0), dragged(50.0))

        assertFalse(swiped.showsLatestButton)
        assertTrue(swiped.after(up).showsLatestButton)
        assertTrue(swiped.after(TouchEvent.Cancelled).showsLatestButton)
        assertTrue(swiped.after(TouchEvent.Stopped).showsLatestButton)
    }

    @Test
    fun `C-28 Latest does not appear for a new candle while a finger is on the chart`() {
        val actions =
            listOf(
                dragged(10.0),
                dragged(0.0, down = 10.0),
                TouchEvent.Held(50.0),
                TouchEvent.Pinched(by = 1.0, startAt = 0.5),
            )
        for (action in actions) {
            val view = newest.after(down, action, grownTo(0..300))
            assertFalse(view.showsLatestButton, "$action")
            assertFalse(view.after(up).showsLatestButton, "$action")
        }
    }

    @Test
    fun `C-28 Latest does not appear during a glide`() {
        val gliding = newest.after(down, dragged(10.0), TouchEvent.Lifted(1_000.0))
        assertFalse(gliding.after(grownTo(0..300)).showsLatestButton)

        val away = gliding.after(TouchEvent.Glided(500.0))
        assertIs<ChartTouch.Gliding>(away.touch)
        assertFalse(away.showsLatestButton)
        assertTrue(away.after(TouchEvent.Glided(60_000.0)).showsLatestButton)
    }

    @Test
    fun `C-28 C-55 Latest waits for the finger that stops a glide unless it is beside the chart`() {
        val away =
            newest.after(
                down,
                dragged(10.0),
                TouchEvent.Lifted(1_000.0),
                TouchEvent.Glided(500.0),
            )

        val caught = away.after(down)
        assertEquals(ChartTouch.Idle, caught.touch)
        assertFalse(caught.showsLatestButton)
        assertTrue(caught.after(up).showsLatestButton)
        assertTrue(away.after(TouchEvent.Touched(onChart = false)).showsLatestButton)
    }

    @Test
    fun `C-28 Latest that shows stays during a touch until the newest candle is on screen`() {
        val touched = scrolledBack.after(down, dragged(-10.0), grownTo(0..300))
        assertTrue(touched.showsLatestButton)

        val atNewest = touched.after(dragged(-900.0))
        assertFalse(atNewest.showsLatestButton)
        assertFalse(atNewest.after(dragged(-800.0)).showsLatestButton)
    }

    @Test
    fun `C-25 a pinch is calculated from the window at its start`() {
        val view =
            scrolledBack.after(
                TouchEvent.Pinched(by = 1.5, startAt = 0.5),
                TouchEvent.Pinched(by = 1.8, startAt = 0.5),
                TouchEvent.Pinched(by = 2.0, startAt = 0.5),
            )

        // Candle 125 is between the fingers, and 25 candles show.
        assertEquals(ChartWindow(first = 112.5, zoom = 25.0), view.window)
    }

    @Test
    fun `C-25 a pinch without candles is ignored`() {
        val empty = newestView(emptyList())

        assertEquals(empty, empty.after(TouchEvent.Pinched(by = 2.0, startAt = 0.5)))
    }

    @Test
    fun `C-25 C-40 two fingers zoom after any one finger action`() {
        val pinch = TouchEvent.Pinched(by = 2.0, startAt = 0.5)
        listOf(
            scrolledBack.after(dragged(0.0, down = 20.0)),
            scrolledBack.after(dragged(20.0)),
            scrolledBack.after(TouchEvent.Held(30.0)),
        ).forEach { assertEquals(ChartWindow(112.5, 25.0), it.after(pinch).window) }
    }

    @Test
    fun `C-40 the finger that stays after a pinch does nothing until it lifts`() {
        val view =
            scrolledBack.after(
                TouchEvent.Pinched(by = 2.0, startAt = 0.5),
                TouchEvent.PinchEnded,
                dragged(70.0),
            )

        assertEquals(ChartWindow(112.5, 25.0), view.window)
        assertEquals(ChartTouch.Ignored, view.touch)
        assertEquals(ChartTouch.Idle, view.after(TouchEvent.Lifted(0.0)).touch)
    }

    @Test
    fun `C-25 C-42 a pinch goes on around its candle when an older page is added`() {
        val pinch = TouchEvent.Pinched(by = 2.0, startAt = 0.5)

        val view = scrolledBack.after(pinch, grownTo(-300..299), pinch)

        assertEquals(ChartWindow(first = 412.5, zoom = 25.0), view.window)
    }

    @Test
    fun `C-29 a new candle during a pinch at the newest candle does not move the view`() {
        val pinch = TouchEvent.Pinched(by = 0.5, startAt = 0.5)
        val before = newest.after(pinch)

        val after = before.after(grownTo(0..300), pinch)

        assertEquals(ChartWindow(first = 200.0, zoom = 100.0), before.window)
        assertEquals(before.window, after.window)
        assertEquals(201.0, after.after(TouchEvent.PinchEnded).window.first)
    }

    @Test
    fun `C-28 C-29 rounding never hides that a new candle is off screen`() {
        // Not every zoom adds up exactly with the place of the first candle.
        (21..149).forEach { zoom ->
            val pinch = TouchEvent.Pinched(by = 50 / (zoom + 1 / 3.0), startAt = 1.0)
            val view = newest.after(pinch, grownTo(-300..300))

            val end = view.after(TouchEvent.PinchEnded).window
            assertEquals(601 - end.zoom, end.first, CLOSE, "zoom $zoom")
        }
    }

    @Test
    fun `C-29 a pinch after a swipe to a new candle does not move back`() {
        val swiped = newest.after(dragged(10.0), grownTo(0..300), dragged(-90.0))

        val view = swiped.after(TouchEvent.Pinched(by = 1.0, startAt = 0.5))

        assertEquals(251.0, view.window.first)
    }

    @Test
    fun `C-29 after a swipe the view follows when it shows the candle that was newest`() {
        val swiped = newest.after(dragged(10.0), dragged(11.0), grownTo(0..300))
        assertEquals(249.5, swiped.window.first)

        assertEquals(251.0, swiped.after(TouchEvent.Lifted(0.0)).window.first)
    }

    @Test
    fun `C-29 after a swipe the view stays when neither newest candle shows`() {
        val swiped = newest.after(dragged(10.0), dragged(110.0), grownTo(0..300))

        assertEquals(200.0, swiped.after(TouchEvent.Lifted(0.0)).window.first)
    }

    @Test
    fun `C-29 a view between the candle that was newest and the newest one stays`() {
        val started = newest.after(dragged(10.0), grownTo(0..399))
        val view = started.after(dragged(-100.0), TouchEvent.Lifted(0.0))

        assertEquals(305.0, view.window.first)
    }

    @Test
    fun `C-29 a swipe without a new candle stays where the finger left it`() {
        val view = newest.after(dragged(10.0), dragged(11.0), TouchEvent.Lifted(0.0))

        assertEquals(249.5, view.window.first)
        assertEquals(251.0, view.after(grownTo(0..300)).window.first)
    }

    @Test
    fun `C-29 C-55 a new candle during a glide shows when the glide stops`() {
        val swiped = newest.after(dragged(10.0), TouchEvent.Lifted(3.0))
        val gliding = swiped.after(TouchEvent.Glided(100.0))

        val grown = gliding.after(grownTo(0..300))

        assertEquals(gliding.window, grown.window)
        assertEquals(251.0, grown.after(TouchEvent.Stopped).window.first)
        assertEquals(251.0, grown.after(TouchEvent.Glided(60_000.0)).window.first)
    }

    @Test
    fun `C-29 a swipe and its glide are one movement`() {
        val gliding =
            newest.after(
                dragged(10.0),
                dragged(11.0),
                grownTo(0..300),
                TouchEvent.Lifted(10.0),
            )

        assertEquals(251.0, gliding.after(dragged(0.0)).window.first)
    }

    @Test
    fun `C-55 a glide slows down at the scrolling rate and ends by itself`() {
        val gliding = scrolledBack.after(dragged(10.0), TouchEvent.Lifted(100.0))

        // 100 points a second are 0.05 candles a millisecond. The factor for 1 s is 432.0351.
        val second = gliding.after(TouchEvent.Glided(1_000.0))
        assertEquals(100 - 0.05 * 432.0351, second.window.first, 0.001)
        assertIs<ChartTouch.Gliding>(second.touch)

        // 0.05 x 499.4998 = 24.97 candles in all. 0.25 candles remain after 2,301 ms.
        assertIs<ChartTouch.Gliding>(gliding.after(TouchEvent.Glided(2_290.0)).touch)
        assertEquals(ChartTouch.Idle, gliding.after(TouchEvent.Glided(2_310.0)).touch)
    }

    @Test
    fun `C-26 letting go without speed does not glide`() {
        val view = scrolledBack.after(dragged(10.0), TouchEvent.Lifted(0.0))

        assertEquals(scrolledBack, view)
    }

    @Test
    fun `C-55 any touch or leaving stops a glide`() {
        val gliding =
            scrolledBack.after(
                dragged(10.0),
                TouchEvent.Lifted(100.0),
                TouchEvent.Glided(500.0),
            )

        assertEquals(ChartTouch.Idle, gliding.after(dragged(0.0)).touch)
        assertEquals(ChartTouch.Idle, gliding.after(TouchEvent.Stopped).touch)
        assertEquals(
            ChartTouch.Crosshair(newestStart, 5.0),
            gliding.after(TouchEvent.Held(5.0)).touch,
        )
        assertIs<ChartTouch.Pinching>(gliding.after(TouchEvent.Pinched(1.0, 0.5)).touch)
        assertEquals(gliding.window, gliding.after(dragged(0.0)).window)
    }

    @Test
    fun `C-55 a glide stops at the oldest candle and a page does not start it again`() {
        val atStart =
            scrolledBack.after(
                dragged(10.0),
                TouchEvent.Lifted(2_000.0),
                TouchEvent.Glided(900.0),
            )
        assertEquals(0.0, atStart.window.first)
        assertEquals(ChartTouch.Idle, atStart.touch)

        val view = atStart.after(grownTo(-300..299), TouchEvent.Glided(1_000.0))

        assertEquals(300.0, view.window.first)
    }

    @Test
    fun `C-55 a glide leaves an end but stops at once when it goes past it`() {
        val back = newest.after(dragged(10.0), TouchEvent.Lifted(100.0), TouchEvent.Glided(0.0))
        assertIs<ChartTouch.Gliding>(back.touch)

        val past = newest.after(dragged(-10.0), TouchEvent.Lifted(-100.0), TouchEvent.Glided(1.0))
        assertEquals(newest, past)
    }

    @Test
    fun `C-55 a page does not change the speed of a glide or make it jump`() {
        val gliding = scrolledBack.after(dragged(10.0), TouchEvent.Lifted(100.0))

        val without = gliding.after(TouchEvent.Glided(600.0))
        val with =
            gliding.after(TouchEvent.Glided(300.0), grownTo(-300..301), TouchEvent.Glided(600.0))

        assertEquals(without.window.first + 300, with.window.first, CLOSE)
    }

    @Test
    fun `C-42 a movement goes to the newest candle when its candles were dropped`() {
        val later = grownTo(900..1_199)

        val gliding = scrolledBack.after(dragged(10.0), TouchEvent.Lifted(100.0), later)
        assertEquals(newestView(candlesOf(900..1_199)), gliding)

        val pinch = TouchEvent.Pinched(by = 1.25, startAt = 1.0)
        val pinching = scrolledBack.after(pinch, later, pinch)
        assertEquals(ChartWindow(first = 260.0, zoom = 40.0), pinching.window)
    }

    @Test
    fun `C-30 a new interval shows its newest 50 candles`() {
        val view = scrolledBack.copy(window = ChartWindow(first = 100.0, zoom = 100.0))
        val quarters = candlesOf(200..499).map { it.copy(interval = "15m") }

        assertEquals(newest, view.after(TouchEvent.IntervalChanged))
        assertEquals(newestView(quarters), view.after(TouchEvent.CandlesChanged(quarters)))
    }

    @Test
    fun `C-30 C-40 a finger that stays down does nothing after a new interval`() {
        val quarters = candlesOf(200..499).map { it.copy(interval = "15m") }
        for (event in listOf(TouchEvent.CandlesChanged(quarters), TouchEvent.IntervalChanged)) {
            for (touch in listOf(
                dragged(right = 0.0, down = 20.0),
                dragged(20.0),
                TouchEvent.Held(50.0),
            )) {
                val view = scrolledBack.after(touch, event)
                assertEquals(ChartTouch.Ignored, view.touch)

                val later = view.after(dragged(right = 60.0), TouchEvent.Held(50.0))
                assertEquals(view, later)
                assertEquals(ChartTouch.Idle, later.after(TouchEvent.Lifted(900.0)).touch)
            }
        }
    }

    @Test
    fun `C-25 C-30 a pinch goes on from 50 candles after a new interval`() {
        val quarters = candlesOf(200..499).map { it.copy(interval = "15m") }
        val view =
            scrolledBack.after(
                TouchEvent.Pinched(by = 2.0, startAt = 0.5),
                TouchEvent.CandlesChanged(quarters),
                TouchEvent.Pinched(by = 2.0, startAt = 0.5),
            )
        assertEquals(newestView(quarters).window, view.window)

        assertEquals(25.0, view.after(TouchEvent.Pinched(by = 4.0, startAt = 0.5)).window.zoom)
    }

    @Test
    fun `C-30 a new interval during a pinch without candles is safe`() {
        val pinch = TouchEvent.Pinched(by = 2.0, startAt = 0.5)
        val empty = scrolledBack.after(pinch, TouchEvent.CandlesChanged(emptyList()))

        val view = empty.after(TouchEvent.IntervalChanged)

        assertEquals(newestView(emptyList()).window, view.window)
    }

    @Test
    fun `C-25 a pinch goes on when the system takes the drag of its first finger`() {
        val pinch = TouchEvent.Pinched(by = 2.0, startAt = 0.5)

        val view = scrolledBack.after(pinch, TouchEvent.Cancelled, pinch)

        assertEquals(25.0, view.window.zoom)
        assertEquals(newest, newest.after(dragged(10.0), TouchEvent.Cancelled))
    }

    @Test
    fun `C-55 a tap too short to be seen as a touch also stops a glide`() {
        val gliding =
            scrolledBack.after(
                dragged(10.0),
                TouchEvent.Lifted(300.0),
                TouchEvent.Glided(100.0),
            )
        assertIs<ChartTouch.Gliding>(gliding.touch)

        val tapped = gliding.after(TouchEvent.Lifted(0.0), TouchEvent.Glided(0.0))

        assertEquals(gliding.copy(touch = ChartTouch.Idle), tapped)
    }

    @Test
    fun `C-29 a hold during a glide goes back to a new candle first`() {
        val gliding = newest.after(dragged(10.0), TouchEvent.Lifted(300.0), grownTo(0..300))
        assertIs<ChartTouch.Gliding>(gliding.touch)

        assertEquals(251.0, gliding.after(TouchEvent.Held(50.0)).window.first)
    }

    @Test
    fun `C-27 the crosshair follows the finger and disappears on release`() {
        val held = newest.after(TouchEvent.Held(50.0))
        assertEquals(ChartTouch.Crosshair(newestStart, 50.0), held.touch)

        val moved = held.after(dragged(right = 20.0, down = 40.0))
        assertEquals(newest.copy(touch = ChartTouch.Crosshair(newestStart, 70.0)), moved)

        assertEquals(newest, moved.after(TouchEvent.Lifted(900.0)))
    }

    @Test
    fun `C-27 C-29 the candles stay still during the crosshair and follow on release`() {
        val held = newest.after(TouchEvent.Held(50.0), grownTo(0..301))
        assertEquals(250.0, held.window.first)
        assertEquals(ChartTouch.Crosshair(newestStart, 50.0), held.touch)

        assertEquals(252.0, held.after(TouchEvent.Lifted(0.0)).window.first)
        assertEquals(252.0, held.after(TouchEvent.Stopped).window.first)
    }

    @Test
    fun `C-27 C-29 the crosshair stays on its candle when older ones are added`() {
        val held = scrolledBack.after(TouchEvent.Held(50.0), grownTo(-300..300))

        assertEquals(400.0, held.window.first)
        assertEquals(400.0, held.after(TouchEvent.Lifted(0.0)).window.first)
    }

    @Test
    fun `C-27 a hold counts only before a drag and only with candles`() {
        assertIs<ChartTouch.Scrolling>(newest.after(dragged(10.0), TouchEvent.Held(60.0)).touch)
        val empty = newestView(emptyList())
        assertEquals(empty, empty.after(TouchEvent.Held(50.0)))
    }
}
