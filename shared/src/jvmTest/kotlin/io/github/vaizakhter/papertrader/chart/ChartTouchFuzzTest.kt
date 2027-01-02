package io.github.vaizakhter.papertrader.chart

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val CLOSE = 1e-6
private const val WIDTH = 350.0

/**
 * CT-4. The expected view is kept in hours, not in places in the list, so that it can be worked
 * out without the code under test: older pages and new candles change no hour on screen.
 */
class ChartTouchFuzzTest {
    private val size = ChartSize(width = WIDTH, height = 400.0, pixel = 1.0 / 3)
    private var followed = 0
    private var stayed = 0
    private var endedAtAnEnd = 0
    private var addedWhileMoving = 0

    @Test
    fun `CT-4 random pinches swipes glides and candles keep the rules of the view`() {
        val seed = Random.nextLong()
        val random = Random(seed)
        repeat(3_000) { round -> Session(random, "Seed $seed round $round").run() }
        val counts = listOf(followed, stayed, endedAtAnEnd, addedWhileMoving)
        assertTrue(counts.all { it > 500 }, "Seed $seed: too few cases $counts")
    }

    private inner class Session(
        private val random: Random,
        private val label: String,
    ) {
        private var oldest = 0
        private var newest = random.nextInt(199, 400)
        private var view = newestView(candlesOf(oldest..newest))
        private var left = newest + 1 - 50.0
        private var zoom = 50.0
        private var isBusy = false
        private var showsLatest = false
        private val end get() = newest + 1 - zoom

        fun run() {
            repeat(12) {
                when (random.nextInt(4)) {
                    0 -> pinch()
                    1 -> addCandles(isMoving = false)
                    else -> swipe()
                }
            }
            send(TouchEvent.IntervalChanged)
            zoom = 50.0
            left = end
            check("interval")
        }

        private fun send(event: TouchEvent) {
            view = nextView(view, event, size)
        }

        private fun touch() {
            isBusy = true
            send(TouchEvent.Touched(onChart = true))
        }

        private fun check(step: String) {
            val at = "$label $step"
            assertEquals(left, oldest + view.window.first, CLOSE, at)
            assertEquals(zoom, view.window.zoom, CLOSE, at)
            assertTrue(view.window.first >= 0, at)
            assertTrue(view.window.first + zoom <= view.candles.size + CLOSE, at)
            showsLatest = left + zoom - newest <= CLOSE && (showsLatest || !isBusy)
            assertEquals(showsLatest, view.showsLatestButton, at)
        }

        private fun addCandles(isMoving: Boolean) {
            val newer = if (random.nextInt(8) == 0) random.nextInt(60) else random.nextInt(2)
            val follows = !isMoving && newer > 0 && left + zoom - newest > CLOSE
            oldest -= if (random.nextBoolean()) random.nextInt(300) else 0
            newest += newer
            if (follows) left = end
            if (isMoving) addedWhileMoving++
            send(TouchEvent.CandlesChanged(candlesOf(oldest..newest)))
            check("candles")
        }

        private fun maybeAddCandles() {
            if (random.nextInt(4) == 0) addCandles(isMoving = true)
        }

        private fun stopped(newestAtStart: Int) {
            val showsOld = newestAtStart + 1 - left > CLOSE && left + zoom - newestAtStart > CLOSE
            if (left + zoom - newest <= CLOSE && showsOld) {
                left = end
                followed++
            } else {
                stayed++
            }
        }

        private fun pinch() {
            val newestAtStart = newest
            touch()
            pinchFrom(newestAtStart)
        }

        private fun pinchFrom(newestAtStart: Int) {
            val fingers = random.nextDouble()
            val newestAtPinch = newest
            val under = left + fingers * zoom
            val zoomAtStart = zoom
            repeat(random.nextInt(1, 6)) {
                val by = random.nextDouble(0.3, 3.0)
                zoom = (zoomAtStart / by).coerceIn(20.0, 150.0)
                left =
                    (under - fingers * zoom)
                        .coerceIn(oldest.toDouble(), newestAtPinch + 1 - zoom)
                send(TouchEvent.Pinched(by, fingers))
                check("pinch")
                maybeAddCandles()
            }
            stopped(newestAtStart)
            send(TouchEvent.PinchEnded)
            check("pinch ended")
            isBusy = false
            send(TouchEvent.Lifted(random.nextDouble(-900.0, 900.0)))
            check("lifted")
        }

        private fun swipe() {
            val newestAtStart = newest
            touch()
            var right = if (random.nextBoolean()) 12.0 else -12.0
            send(dragged(right, down = 11.0))
            repeat(random.nextInt(1, 6)) {
                val by = random.nextDouble(-400.0, 400.0)
                right += by
                left = (left - by / WIDTH * zoom).coerceIn(oldest.toDouble(), end)
                send(dragged(right, down = random.nextDouble(-900.0, 900.0)))
                check("swipe")
                maybeAddCandles()
            }
            if (random.nextInt(5) == 0) return pinchFrom(newestAtStart)
            glide(newestAtStart)
        }

        private fun glide(newestAtStart: Int) {
            val pointsPerSecond = random.nextDouble(-3_000.0, 3_000.0)
            val speed = -pointsPerSecond / 1_000 / WIDTH * zoom
            val from = left
            // The sum of 0.998^t from now to the end of time is 1 / -ln(0.998).
            val whole = speed / -ln(0.998)
            val pixel = zoom / WIDTH / 3
            send(TouchEvent.Lifted(pointsPerSecond))
            var time = 0.0
            var moves = abs(whole) >= pixel
            if (!moves) stopped(newestAtStart)
            isBusy = moves
            check("let go")
            repeat(8) {
                if (!moves) return@repeat
                if (random.nextInt(10) == 0) {
                    stopped(newestAtStart)
                    touch()
                    check("caught")
                    isBusy = false
                    send(TouchEvent.Lifted(0.0))
                    check("caught and let go")
                    moves = false
                    return@repeat
                }
                time += random.nextDouble(1.0, 1_500.0)
                val wanted = from + whole * (1 - 0.998.pow(time))
                left = wanted.coerceIn(oldest.toDouble(), end)
                val isAtEnd = left != wanted
                if (isAtEnd) endedAtAnEnd++
                if (isAtEnd || abs(whole) * 0.998.pow(time) < pixel) {
                    stopped(newestAtStart)
                    moves = false
                    isBusy = false
                }
                send(TouchEvent.Glided(time))
                check("glide")
                if (moves) maybeAddCandles()
            }
            if (moves) {
                stopped(newestAtStart)
                isBusy = false
                send(TouchEvent.Stopped)
                check("stopped")
            }
            addCandles(isMoving = false)
            send(TouchEvent.Glided(time + 50))
            check("after the glide")
        }
    }
}
