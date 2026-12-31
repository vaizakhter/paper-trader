package io.github.vaizakhter.papertrader.price

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flow

sealed interface CandleEvent {
    data class Update(
        val update: CandleUpdate,
    ) : CandleEvent

    data object Reload : CandleEvent
}

private const val CANDLE_BUFFER_SIZE = 64

internal class CandleBuffer {
    private class Numbered(
        val number: Long,
        val event: CandleEvent,
    )

    private val waiting =
        MutableSharedFlow<Numbered>(
            extraBufferCapacity = CANDLE_BUFFER_SIZE,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )
    private var lastNumber = 0L

    val events: Flow<CandleEvent> =
        flow {
            var expected: Long? = null
            waiting.collect {
                if (expected != null && it.number != expected) emit(CandleEvent.Reload)
                expected = it.number + 1
                emit(it.event)
            }
        }

    fun add(event: CandleEvent) {
        lastNumber++
        waiting.tryEmit(Numbered(lastNumber, event))
    }
}
