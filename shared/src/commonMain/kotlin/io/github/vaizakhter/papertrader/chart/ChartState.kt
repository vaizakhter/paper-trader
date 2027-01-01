package io.github.vaizakhter.papertrader.chart

sealed interface ChartState {
    data object Hidden : ChartState

    data object Loading : ChartState

    data object Refreshing : ChartState

    data object Ready : ChartState

    data object Outdated : ChartState

    data object Failed : ChartState
}

sealed interface ChartEvent {
    data class Shown(
        val saved: Boolean,
    ) : ChartEvent

    data object Hide : ChartEvent

    data object LoadOk : ChartEvent

    data object LoadFailed : ChartEvent

    data class IntervalChanged(
        val saved: Boolean,
    ) : ChartEvent

    data object GapFound : ChartEvent

    data object Retry : ChartEvent

    data object LiveCandle : ChartEvent
}

private fun loadingOrRefreshing(saved: Boolean): ChartState =
    if (saved) ChartState.Refreshing else ChartState.Loading

fun nextChart(
    state: ChartState,
    event: ChartEvent,
): ChartState =
    when (event) {
        is ChartEvent.Shown -> {
            when (state) {
                ChartState.Hidden -> loadingOrRefreshing(event.saved)

                ChartState.Loading,
                ChartState.Refreshing,
                ChartState.Ready,
                ChartState.Outdated,
                ChartState.Failed,
                -> state
            }
        }

        ChartEvent.Hide -> {
            when (state) {
                ChartState.Hidden -> state

                ChartState.Loading,
                ChartState.Refreshing,
                ChartState.Ready,
                ChartState.Outdated,
                ChartState.Failed,
                -> ChartState.Hidden
            }
        }

        ChartEvent.LoadOk -> {
            when (state) {
                ChartState.Loading,
                ChartState.Refreshing,
                -> ChartState.Ready

                ChartState.Hidden,
                ChartState.Ready,
                ChartState.Outdated,
                ChartState.Failed,
                -> state
            }
        }

        ChartEvent.LoadFailed -> {
            when (state) {
                ChartState.Loading -> ChartState.Failed

                ChartState.Refreshing -> ChartState.Outdated

                ChartState.Hidden,
                ChartState.Ready,
                ChartState.Outdated,
                ChartState.Failed,
                -> state
            }
        }

        is ChartEvent.IntervalChanged -> {
            when (state) {
                ChartState.Hidden -> state

                ChartState.Loading,
                ChartState.Refreshing,
                ChartState.Ready,
                ChartState.Outdated,
                ChartState.Failed,
                -> loadingOrRefreshing(event.saved)
            }
        }

        ChartEvent.GapFound -> {
            when (state) {
                ChartState.Ready -> ChartState.Refreshing

                ChartState.Hidden,
                ChartState.Loading,
                ChartState.Refreshing,
                ChartState.Outdated,
                ChartState.Failed,
                -> state
            }
        }

        ChartEvent.Retry -> {
            when (state) {
                ChartState.Outdated -> ChartState.Refreshing

                ChartState.Failed -> ChartState.Loading

                ChartState.Hidden,
                ChartState.Loading,
                ChartState.Refreshing,
                ChartState.Ready,
                -> state
            }
        }

        ChartEvent.LiveCandle -> {
            state
        }
    }
