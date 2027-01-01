package io.github.vaizakhter.papertrader.orders

import io.github.vaizakhter.papertrader.price.LivePrice
import io.github.vaizakhter.papertrader.price.Network
import io.github.vaizakhter.papertrader.price.SYMBOL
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
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random
import kotlin.time.TimeSource

/** The real LivePrice on a socket that opens at once. `shared` may not use the fakes (N-23). */
internal class PriceFeed(
    time: TimeSource.WithComparableMarks,
    dispatcher: CoroutineDispatcher,
) {
    @Volatile private var open: Channel<SocketEvent>? = null
    private var lastTradeId = 0L

    /** Connections and sent messages (T-9). */
    val requests = AtomicInteger()
    val isOpen: Boolean get() = open != null

    private val socket =
        object : Socket {
            override fun connect(
                address: String,
                send: Flow<String>,
            ) = flow {
                requests.incrementAndGet()
                val events = Channel<SocketEvent>(Channel.UNLIMITED)
                try {
                    coroutineScope {
                        val sending = launch { send.collect { requests.incrementAndGet() } }
                        emit(SocketEvent.Open)
                        open = events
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
            SYMBOL,
        )

    fun send(cents: Long) {
        val dollars = "${cents / 100}.${(cents % 100).toString().padStart(2, '0')}000000"
        checkNotNull(open) { "Not connected" }
            .trySend(SocketEvent.Text(trade("\"$dollars\"", "${++lastTradeId}")))
    }

    fun drop() {
        open?.trySend(SocketEvent.Closed)
    }
}
