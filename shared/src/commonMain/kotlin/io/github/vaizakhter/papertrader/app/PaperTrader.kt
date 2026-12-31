package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.storage.SampleOpenings
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** What Home shows until `add-home` builds the real screen. */
sealed interface SampleState {
    data object Loading : SampleState

    data object Failed : SampleState

    data class Opened(
        val times: Long,
    ) : SampleState
}

/** Joins the parts of the app. There is one for the whole app. */
class PaperTrader internal constructor(
    private val network: AutoCloseable,
    databaseDispatcher: CoroutineDispatcher,
    private val openDatabase: () -> SampleOpenings,
) {
    private val scope = CoroutineScope(databaseDispatcher)
    private val mutableState = MutableStateFlow<SampleState>(SampleState.Loading)
    val state: StateFlow<SampleState> = mutableState.asStateFlow()

    fun open() {
        scope.launch { mutableState.value = addOpening() }
    }

    // Each driver throws its own kind of exception, so K-6 turns all of them into one result here.
    private fun addOpening(): SampleState =
        try {
            SampleState.Opened(openDatabase().add())
        } catch (_: Exception) {
            SampleState.Failed
        }

    fun close() {
        scope.cancel()
        network.close()
    }
}
