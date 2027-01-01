package io.github.vaizakhter.papertrader.app

internal sealed interface DatabaseState {
    data object Opening : DatabaseState

    data object Ready : DatabaseState

    data class Failed(
        val problem: DataProblem,
    ) : DatabaseState
}

internal enum class DataProblem { CannotOpen, DoesNotMatch }

internal sealed interface DatabaseEvent {
    data object OpenOK : DatabaseEvent

    data class OpenFailed(
        val problem: DataProblem,
    ) : DatabaseEvent

    data object ReadFailed : DatabaseEvent

    data object Retry : DatabaseEvent

    data object ResetConfirmed : DatabaseEvent
}

internal fun next(
    state: DatabaseState,
    event: DatabaseEvent,
): DatabaseState =
    when (state) {
        DatabaseState.Opening -> afterOpening(event)
        DatabaseState.Ready -> afterReady(event)
        is DatabaseState.Failed -> afterFailed(state, event)
    }

private fun afterOpening(event: DatabaseEvent): DatabaseState =
    when (event) {
        DatabaseEvent.OpenOK -> DatabaseState.Ready

        is DatabaseEvent.OpenFailed -> DatabaseState.Failed(event.problem)

        DatabaseEvent.ReadFailed,
        DatabaseEvent.Retry,
        DatabaseEvent.ResetConfirmed,
        -> DatabaseState.Opening
    }

private fun afterReady(event: DatabaseEvent): DatabaseState =
    when (event) {
        DatabaseEvent.ReadFailed -> DatabaseState.Failed(DataProblem.CannotOpen)

        DatabaseEvent.OpenOK,
        is DatabaseEvent.OpenFailed,
        DatabaseEvent.Retry,
        DatabaseEvent.ResetConfirmed,
        -> DatabaseState.Ready
    }

private fun afterFailed(
    state: DatabaseState.Failed,
    event: DatabaseEvent,
): DatabaseState =
    when (event) {
        DatabaseEvent.Retry, DatabaseEvent.ResetConfirmed -> DatabaseState.Opening
        DatabaseEvent.OpenOK, is DatabaseEvent.OpenFailed, DatabaseEvent.ReadFailed -> state
    }
