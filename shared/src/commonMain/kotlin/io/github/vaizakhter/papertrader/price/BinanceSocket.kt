package io.github.vaizakhter.papertrader.price

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.request.prepareGet
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.websocket.Frame
import io.ktor.websocket.WebSocketSession
import io.ktor.websocket.close
import io.ktor.websocket.readText
import io.ktor.websocket.send
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

private val LONGEST_CLOSE = 2.seconds

internal class RefusedException(
    val status: Int,
    val retryAfter: String?,
) : Exception("Binance answered with $status")

internal class BinanceSocket(
    client: HttpClient,
) : Socket {
    private val client = client.config { followRedirects = false }

    override fun connect(
        address: String,
        send: Flow<String>,
    ): Flow<SocketEvent> =
        channelFlow {
            val opened = CompletableDeferred<WebSocketSession>()
            val ended = CompletableDeferred<SocketEvent>()
            // Ktor cuts the connection when the coroutine that opened it is cancelled.
            // With its own job, it can still be closed properly.
            val connection =
                CoroutineScope(coroutineContext + Job()).launch {
                    ended.complete(talk(address, send, opened, ended) { channel.trySend(it) })
                }
            try {
                channel.trySend(ended.await())
            } finally {
                withContext(NonCancellable) {
                    if (opened.isCompleted) {
                        withTimeoutOrNull(LONGEST_CLOSE) {
                            opened.await().close()
                            connection.join()
                        }
                    }
                    connection.cancelAndJoin()
                }
            }
        }.buffer(Channel.UNLIMITED)

    private suspend fun talk(
        address: String,
        send: Flow<String>,
        opened: CompletableDeferred<WebSocketSession>,
        ended: CompletableDeferred<SocketEvent>,
        onEvent: (SocketEvent) -> Unit,
    ): SocketEvent =
        try {
            client.prepareGet(address).execute { response ->
                if (response.status != HttpStatusCode.SwitchingProtocols) {
                    val retryAfter = response.headers[HttpHeaders.RetryAfter]
                    throw RefusedException(response.status.value, retryAfter)
                }
                val session = response.body<DefaultClientWebSocketSession>()
                opened.complete(session)
                onEvent(SocketEvent.Open)
                exchangeTexts(session, send, onEvent)
                // Ktor 3.6.3 on the JVM can wait for ever here after a drop while the app sends.
                ended.complete(SocketEvent.Closed)
            }
            SocketEvent.Closed
        } catch (refused: RefusedException) {
            SocketEvent.Refused(refused.status, refused.retryAfter?.toLongOrNull()?.seconds)
        } catch (_: Exception) {
            // Ktor also throws a CancellationException when Binance ends the connection.
            currentCoroutineContext().ensureActive()
            SocketEvent.Closed
        }

    private suspend fun exchangeTexts(
        session: WebSocketSession,
        send: Flow<String>,
        onEvent: (SocketEvent) -> Unit,
    ) = coroutineScope {
        val sending = launch { send.collect { session.send(it) } }
        for (frame in session.incoming) {
            onEvent(SocketEvent.Text(if (frame is Frame.Text) frame.readText() else ""))
        }
        sending.cancel()
    }
}
