package io.github.vaizakhter.papertrader.fakes

import io.github.vaizakhter.papertrader.price.Network
import io.github.vaizakhter.papertrader.price.Socket
import io.github.vaizakhter.papertrader.price.SocketEvent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow

class FakeNetwork : Network {
    override val online = MutableStateFlow(true)
}

class FakeSocket : Socket {
    private val connections = Channel<FakeConnection>(Channel.UNLIMITED)

    override fun connect(
        address: String,
        send: Flow<String>,
    ): Flow<SocketEvent> =
        flow {
            val connection = FakeConnection(address)
            connections.send(connection)
            try {
                for (delivery in connection.deliveries) {
                    try {
                        emit(delivery.event)
                        delivery.taken.complete(true)
                    } finally {
                        delivery.taken.complete(false)
                    }
                    if (delivery.event == SocketEvent.Closed) break
                }
            } finally {
                connection.deliveries.cancel()
            }
        }

    suspend fun nextConnection(): FakeConnection = connections.receive()

    fun hasNoNewConnection(): Boolean = connections.tryReceive().isFailure
}

class FakeConnection internal constructor(
    val address: String,
) {
    internal class Delivery(
        val event: SocketEvent,
    ) {
        val taken = CompletableDeferred<Boolean>()
    }

    internal val deliveries =
        Channel<Delivery>(Channel.UNLIMITED) { it.taken.complete(false) }

    suspend fun deliver(event: SocketEvent): Boolean {
        val delivery = Delivery(event)
        return deliveries.trySend(delivery).isSuccess && delivery.taken.await()
    }

    suspend fun deliver(text: String): Boolean = deliver(SocketEvent.Text(text))
}
