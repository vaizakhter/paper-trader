package io.github.vaizakhter.papertrader.chart

sealed interface OlderState {
    data object Idle : OlderState

    data object Loading : OlderState

    data object Failed : OlderState

    data object End : OlderState
}

enum class OlderEvent { NearStart, PageOk, PageLast, PageFailed, Retry, Reset }

internal fun nextOlder(
    state: OlderState,
    event: OlderEvent,
): OlderState =
    when (event) {
        OlderEvent.NearStart -> if (state == OlderState.Idle) OlderState.Loading else state
        OlderEvent.PageOk -> if (state == OlderState.Loading) OlderState.Idle else state
        OlderEvent.PageLast -> if (state == OlderState.Loading) OlderState.End else state
        OlderEvent.PageFailed -> if (state == OlderState.Loading) OlderState.Failed else state
        OlderEvent.Retry -> if (state == OlderState.Failed) OlderState.Loading else state
        OlderEvent.Reset -> OlderState.Idle
    }
