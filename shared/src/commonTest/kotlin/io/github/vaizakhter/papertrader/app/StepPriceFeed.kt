package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.price.LivePrice
import io.github.vaizakhter.papertrader.price.Network
import io.github.vaizakhter.papertrader.price.Socket
import io.github.vaizakhter.papertrader.price.SocketEvent
import io.github.vaizakhter.papertrader.price.trade
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlin.concurrent.Volatile
import kotlin.random.Random
import kotlin.time.TimeSource

/** A socket that opens at once and accepts prices through a channel. */
internal class StepPriceFeed(
    time: TimeSource.WithComparableMarks,
    dispatcher: CoroutineDispatcher,
) {
    @Volatile private var open: Channel<SocketEvent>? = null

    @Volatile var connections = 0
    private var lastTradeId = 0L

    private val socket =
        object : Socket {
            override fun connect(
                address: String,
                send: Flow<String>,
            ) = flow {
                connections++
                val events = Channel<SocketEvent>(Channel.UNLIMITED)
                try {
                    coroutineScope {
                        val sending = launch { send.collect {} }
                        open = events
                        emit(SocketEvent.Open)
                        for (event in events) {
                            emit(event)
                            if (event == SocketEvent.Closed) break
                        }
                        sending.cancel()
                    }
                } finally {
                    if (open === events) open = null
                }
            }
        }

    val livePrice =
        LivePrice(
            socket,
            object : Network {
                override val online = MutableStateFlow(true)
            },
            time,
            dispatcher,
            Random(1),
            "btcusdt",
        )

    val isOpen: Boolean get() = open != null

    fun send(cents: Long) {
        val dollars = "${cents / 100}.${(cents % 100).toString().padStart(2, '0')}000000"
        checkNotNull(open) { "Not connected" }
            .trySend(SocketEvent.Text(trade("\"$dollars\"", "${++lastTradeId}")))
    }

    fun drop() {
        open?.trySend(SocketEvent.Closed)
    }
}
