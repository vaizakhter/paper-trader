package io.github.vaizakhter.papertrader.price

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlin.time.Duration

interface Socket {
    fun connect(
        address: String,
        send: Flow<String>,
    ): Flow<SocketEvent>
}

sealed interface SocketEvent {
    data object Open : SocketEvent

    data class Text(
        val text: String,
    ) : SocketEvent

    data class Refused(
        val status: Int,
        val retryAfter: Duration?,
    ) : SocketEvent

    data object Closed : SocketEvent
}

interface Network {
    val online: StateFlow<Boolean>
}
