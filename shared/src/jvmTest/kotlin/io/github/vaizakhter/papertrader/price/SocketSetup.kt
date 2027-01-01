package io.github.vaizakhter.papertrader.price

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.websocket.WebSockets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.toList
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

// 2.8
internal const val STREAM = "/stream?streams=btcusdt@aggTrade/btcusdt@kline_15m"

internal class Connection(
    scope: CoroutineScope,
    events: Flow<SocketEvent>,
) {
    val events = Channel<SocketEvent>(Channel.UNLIMITED)
    private var error: Throwable? = null
    val job =
        scope.launch {
            try {
                events.collect { this@Connection.events.send(it) }
            } catch (thrown: Throwable) {
                error = thrown
                throw thrown
            } finally {
                this@Connection.events.close()
            }
        }

    suspend fun rest(): List<SocketEvent> {
        val rest = events.toList()
        job.join()
        assertNull(error, "The app did not cancel, so nothing may be thrown")
        return rest
    }
}

internal class SocketSetup(
    val scope: CoroutineScope,
    val binance: FakeBinance,
    client: HttpClient,
) {
    val socket = BinanceSocket(client)
    var isSending = false
        private set

    fun neverEnding(vararg texts: String): Flow<String> =
        flow {
            isSending = true
            try {
                texts.forEach { emit(it) }
                awaitCancellation()
            } finally {
                isSending = false
            }
        }

    fun connect(
        send: Flow<String> = neverEnding(),
        address: String = "ws://${binance.host}$STREAM",
    ) = Connection(scope, socket.connect(address, send))
}

internal suspend fun eventually(isTrue: suspend () -> Boolean) {
    while (!isTrue()) delay(5.milliseconds)
}

// The test does not wait for its own coroutines, because a close that never ends cannot be cancelled.
internal fun socketTest(body: suspend SocketSetup.() -> Unit) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))
    val binance = FakeBinance()
    val client = HttpClient(CIO) { install(WebSockets) }
    try {
        val test = scope.async { SocketSetup(scope, binance.start(), client).body() }
        runBlocking { withTimeout(10.seconds) { test.await() } }
    } finally {
        scope.cancel()
        client.close()
        binance.close()
    }
}
