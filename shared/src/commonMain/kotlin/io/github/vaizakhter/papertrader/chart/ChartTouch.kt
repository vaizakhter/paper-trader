package io.github.vaizakhter.papertrader.chart

import io.github.vaizakhter.papertrader.price.CandleUpdate
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

private const val DECIDING_POINTS = 10.0
private const val BACK_SWIPE_POINTS = 20.0
private const val MILLISECONDS_PER_SECOND = 1_000

sealed interface ChartTouch {
    data object Idle : ChartTouch

    data object Ignored : ChartTouch

    sealed interface Movement : ChartTouch {
        val newestAtStart: Instant
    }

    data class Crosshair(
        override val newestAtStart: Instant,
        val x: Double,
    ) : Movement

    data class Scrolling(
        override val newestAtStart: Instant,
        val right: Double,
    ) : Movement

    data class Pinching(
        override val newestAtStart: Instant,
        val newestAtPinch: Instant,
        val from: ChartWindow,
        val startedBy: Double,
        val by: Double,
    ) : Movement

    data class Gliding(
        override val newestAtStart: Instant,
        val from: ChartWindow,
        val candlesPerMillisecond: Double,
    ) : Movement
}

sealed interface TouchEvent {
    data class Touched(
        val onChart: Boolean,
    ) : TouchEvent

    data class Dragged(
        val startFromScreenEdge: Double,
        val x: Double,
        val right: Double,
        val down: Double,
    ) : TouchEvent

    data class Held(
        val x: Double,
    ) : TouchEvent

    data class Pinched(
        val by: Double,
        val startAt: Double,
    ) : TouchEvent

    data object PinchEnded : TouchEvent

    data class Lifted(
        val pointsPerSecond: Double,
    ) : TouchEvent

    data class Glided(
        val milliseconds: Double,
    ) : TouchEvent

    data object Stopped : TouchEvent

    data object Cancelled : TouchEvent

    data object Latest : TouchEvent

    data object IntervalChanged : TouchEvent

    data class CandlesChanged(
        val candles: List<CandleUpdate>,
    ) : TouchEvent
}

data class ChartView(
    val candles: List<CandleUpdate>,
    val window: ChartWindow,
    val touch: ChartTouch,
    val isTouched: Boolean = false,
    val showsLatestButton: Boolean = false,
) {
    internal val isNewestOffScreen: Boolean
        get() = candles.isNotEmpty() && !window.showsNewest(candles.size)

    val oldestOnScreen: Instant?
        get() = candles.getOrNull(window.first.toInt())?.start
}

fun newestView(candles: List<CandleUpdate>): ChartView =
    ChartView(candles, newestWindow(candles.size), ChartTouch.Idle)

fun nextView(
    view: ChartView,
    event: TouchEvent,
    size: ChartSize,
): ChartView {
    val next = view.after(event, size)
    val isTouched =
        when (event) {
            is TouchEvent.Touched -> {
                event.onChart
            }

            is TouchEvent.Lifted,
            TouchEvent.Cancelled,
            TouchEvent.Stopped,
            -> {
                false
            }

            is TouchEvent.Dragged,
            is TouchEvent.Held,
            is TouchEvent.Pinched,
            TouchEvent.PinchEnded,
            is TouchEvent.Glided,
            TouchEvent.Latest,
            TouchEvent.IntervalChanged,
            is TouchEvent.CandlesChanged,
            -> {
                view.isTouched
            }
        }
    val isBusy = isTouched || next.touch is ChartTouch.Movement
    return next.copy(
        isTouched = isTouched,
        showsLatestButton = next.isNewestOffScreen && (view.showsLatestButton || !isBusy),
    )
}

private fun ChartView.after(
    event: TouchEvent,
    size: ChartSize,
): ChartView =
    when (event) {
        is TouchEvent.Touched -> stopped()
        is TouchEvent.Dragged -> dragged(event, size)
        is TouchEvent.Held -> held(event)
        is TouchEvent.Pinched -> pinched(event)
        TouchEvent.PinchEnded -> pinchEnded()
        is TouchEvent.Lifted -> lifted(event, size)
        is TouchEvent.Glided -> glided(event.milliseconds.milliseconds, size)
        TouchEvent.Stopped -> stopped()
        TouchEvent.Cancelled -> if (touch is ChartTouch.Pinching) this else stopped()
        TouchEvent.Latest -> latest()
        TouchEvent.IntervalChanged -> withNewInterval(candles)
        is TouchEvent.CandlesChanged -> withCandles(event.candles)
    }

private fun ChartView.dragged(
    drag: TouchEvent.Dragged,
    size: ChartSize,
): ChartView =
    when (touch) {
        ChartTouch.Idle -> {
            copy(touch = decide(drag))
        }

        is ChartTouch.Gliding -> {
            stopped().dragged(drag, size)
        }

        is ChartTouch.Scrolling -> {
            val by = (touch.right - drag.right) * candlesPerPoint(size)
            copy(
                window = window.moved(by, candles.size),
                touch = touch.copy(right = drag.right),
            )
        }

        is ChartTouch.Crosshair -> {
            copy(touch = touch.copy(x = drag.x))
        }

        ChartTouch.Ignored,
        is ChartTouch.Pinching,
        -> {
            this
        }
    }

private fun ChartView.decide(drag: TouchEvent.Dragged): ChartTouch {
    if (hypot(drag.right, drag.down) < DECIDING_POINTS) return ChartTouch.Idle
    val isSideways = abs(drag.right) > abs(drag.down)
    val isBackSwipe = drag.startFromScreenEdge <= BACK_SWIPE_POINTS
    val newest = candles.lastOrNull()
    if (!isSideways || isBackSwipe || newest == null) return ChartTouch.Ignored
    return ChartTouch.Scrolling(newest.start, drag.right)
}

private fun ChartView.held(hold: TouchEvent.Held): ChartView =
    when (touch) {
        ChartTouch.Idle,
        is ChartTouch.Gliding,
        -> {
            if (candles.isEmpty()) {
                this
            } else {
                stopped().copy(
                    touch = ChartTouch.Crosshair(candles.last().start, hold.x),
                )
            }
        }

        ChartTouch.Ignored,
        is ChartTouch.Crosshair,
        is ChartTouch.Scrolling,
        is ChartTouch.Pinching,
        -> {
            this
        }
    }

private fun ChartView.pinched(pinch: TouchEvent.Pinched): ChartView {
    val newest = candles.lastOrNull()?.start ?: return this
    val pinching =
        touch as? ChartTouch.Pinching
            ?: ChartTouch.Pinching(
                newestAtStart = (touch as? ChartTouch.Movement)?.newestAtStart ?: newest,
                newestAtPinch = newest,
                from = window,
                startedBy = 1.0,
                by = pinch.by,
            )
    val end = indexOf(pinching.newestAtPinch) + 1
    return copy(
        window = pinching.from.zoomed(pinch.by / pinching.startedBy, pinch.startAt, end),
        touch = pinching.copy(by = pinch.by),
    )
}

private fun ChartView.withNewInterval(after: List<CandleUpdate>): ChartView {
    val view = newestView(after)
    return when (touch) {
        ChartTouch.Idle,
        is ChartTouch.Gliding,
        -> {
            view
        }

        ChartTouch.Ignored,
        is ChartTouch.Crosshair,
        is ChartTouch.Scrolling,
        -> {
            view.copy(touch = ChartTouch.Ignored)
        }

        is ChartTouch.Pinching -> {
            val newest = after.lastOrNull()?.start ?: return view
            view.copy(
                touch = ChartTouch.Pinching(newest, newest, view.window, touch.by, touch.by),
            )
        }
    }
}

private fun ChartView.pinchEnded(): ChartView =
    if (touch is ChartTouch.Pinching) stopped().copy(touch = ChartTouch.Ignored) else this

private fun ChartView.lifted(
    lift: TouchEvent.Lifted,
    size: ChartSize,
): ChartView =
    when (touch) {
        is ChartTouch.Scrolling -> {
            val speed = -lift.pointsPerSecond / MILLISECONDS_PER_SECOND * candlesPerPoint(size)
            copy(touch = ChartTouch.Gliding(touch.newestAtStart, window, speed))
                .glided(Duration.ZERO, size)
        }

        ChartTouch.Idle,
        ChartTouch.Ignored,
        is ChartTouch.Gliding,
        is ChartTouch.Crosshair,
        is ChartTouch.Pinching,
        -> {
            stopped()
        }
    }

private fun ChartView.glided(
    time: Duration,
    size: ChartSize,
): ChartView {
    if (touch !is ChartTouch.Gliding) return this
    val distance = glideDistance(touch.candlesPerMillisecond, time)
    val rest = glideDistance(touch.candlesPerMillisecond, Duration.INFINITE) - distance
    val glided = copy(window = touch.from.moved(distance, candles.size))
    val isPastAnEnd = glided.window.first != touch.from.first + distance
    val isBelowAPixel = abs(rest) < size.pixel * candlesPerPoint(size)
    return if (isPastAnEnd || isBelowAPixel) glided.stopped() else glided
}

private fun ChartView.stopped(): ChartView {
    val follows =
        touch is ChartTouch.Movement &&
            isNewestOffScreen &&
            window.shows(indexOf(touch.newestAtStart), candles.size)
    return if (follows) latest() else copy(touch = ChartTouch.Idle)
}

private fun ChartView.latest(): ChartView =
    copy(window = newestWindow(candles.size, window.zoom), touch = ChartTouch.Idle)

private fun ChartView.withCandles(after: List<CandleUpdate>): ChartView {
    val interval = candles.firstOrNull()?.interval
    if (interval != null && after.isNotEmpty() && after.first().interval != interval) {
        return withNewInterval(after)
    }
    if (touch !is ChartTouch.Movement) {
        return ChartView(after, window.afterChange(candles, after), touch)
    }
    val sameCandles = window.onSameCandles(candles, after)
    val next = sameCandles ?: newestWindow(after.size, window.zoom)
    val added = next.first - window.first
    return ChartView(
        candles = after,
        window = next,
        touch =
            when (touch) {
                is ChartTouch.Crosshair,
                is ChartTouch.Scrolling,
                -> {
                    touch
                }

                is ChartTouch.Pinching -> {
                    touch.copy(
                        newestAtPinch =
                            after.lastOrNull()?.start.takeIf { sameCandles == null }
                                ?: touch.newestAtPinch,
                        from = touch.from.copy(first = touch.from.first + added),
                    )
                }

                is ChartTouch.Gliding -> {
                    if (sameCandles == null) {
                        ChartTouch.Idle
                    } else {
                        touch.copy(from = touch.from.copy(first = touch.from.first + added))
                    }
                }
            },
    )
}

private fun ChartView.indexOf(start: Instant): Int = candles.indexOfLast { it.start <= start }

private fun ChartView.candlesPerPoint(size: ChartSize): Double =
    window.shown(candles.size) / size.width
