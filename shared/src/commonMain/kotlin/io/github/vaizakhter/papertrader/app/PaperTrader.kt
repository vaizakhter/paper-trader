package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.storage.SampleOpenings
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface SampleState {
    data object Loading : SampleState

    data object Failed : SampleState

    data class Opened(
        val times: Long,
    ) : SampleState
}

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

    // Each driver throws its own kind of exception (K-6).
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
