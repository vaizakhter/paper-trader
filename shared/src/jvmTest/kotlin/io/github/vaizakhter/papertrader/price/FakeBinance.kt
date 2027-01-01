package io.github.vaizakhter.papertrader.price

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.header
import io.ktor.server.request.uri
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.ByteWriteChannel
import io.ktor.utils.io.readByte
import io.ktor.utils.io.readFully
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import java.io.IOException
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.CoroutineContext
import kotlin.io.encoding.Base64
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

// RFC 6455, 1.3 and 5.2.
private const val HANDSHAKE_ID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
internal const val MORE = 0
internal const val TEXT = 1
internal const val BINARY = 2
internal const val CLOSE = 8
internal const val PING = 9
internal const val PONG = 10
private const val LAST = 0x80
private const val LENGTH = 0x7F
private const val TWO_BYTE_LENGTH = 126
private const val EIGHT_BYTE_LENGTH = 127

internal fun frame(
    kind: Int,
    content: ByteArray,
    isLast: Boolean = true,
): ByteArray {
    val first = (if (isLast) LAST or kind else kind).toByte()
    val head = ByteBuffer.allocate(10).put(first)
    when {
        content.size < TWO_BYTE_LENGTH -> head.put(content.size.toByte())
        content.size <= 0xFFFF -> head.put(126).putShort(content.size.toShort())
        else -> head.put(127).putLong(content.size.toLong())
    }
    return head.array().copyOf(head.position()) + content
}

internal data class Received(
    val kind: Int,
    val text: String,
)

internal class Line(
    private val input: ByteReadChannel,
    private val output: ByteWriteChannel,
    private val closeAnswer: Duration?,
    private val isReading: Boolean,
) {
    val received = Channel<Received>(Channel.UNLIMITED)
    val ended = CompletableDeferred<Unit>()

    @Volatile
    var wasAskedToClose = false
        private set
    private val dropped = CompletableDeferred<Unit>()

    suspend fun write(bytes: ByteArray) {
        output.writeFully(bytes)
        output.flush()
    }

    suspend fun text(text: String) = write(frame(TEXT, text.encodeToByteArray()))

    suspend fun close() = write(frame(CLOSE, byteArrayOf(0x03, 0xE8.toByte())))

    fun drop() {
        dropped.complete(Unit)
    }

    suspend fun serve(scope: CoroutineScope) {
        val reading =
            scope.launch {
                if (!isReading) awaitCancellation()
                try {
                    while (true) read()
                } catch (_: IOException) {
                    if (wasAskedToClose && closeAnswer == null) untilCutOff()
                    ended.complete(Unit)
                    dropped.complete(Unit)
                }
            }
        dropped.await()
        reading.cancelAndJoin()
        ended.complete(Unit)
    }

    // Ktor's client ends its half of the line after its close, and only a write finds the cut-off.
    private suspend fun untilCutOff() {
        try {
            while (true) {
                write(frame(PONG, byteArrayOf()))
                delay(10.milliseconds)
            }
        } catch (_: IOException) {
            return
        }
    }

    private suspend fun read() {
        val kind = input.readByte().toInt() and 0x0F
        val length = input.readByte().toInt() and LENGTH
        val size =
            when (length) {
                TWO_BYTE_LENGTH -> ByteBuffer.wrap(bytes(2)).short.toInt() and 0xFFFF
                EIGHT_BYTE_LENGTH -> ByteBuffer.wrap(bytes(8)).long.toInt()
                else -> length
            }
        val mask = bytes(4)
        val content = bytes(size)
        for (i in content.indices) {
            content[i] =
                (content[i].toInt() xor mask[i % 4].toInt()).toByte()
        }
        if (kind == CLOSE) {
            wasAskedToClose = true
            if (closeAnswer != null) {
                delay(closeAnswer)
                write(frame(CLOSE, content))
            }
        }
        received.send(Received(kind, content.decodeToString()))
    }

    private suspend fun bytes(count: Int) = ByteArray(count).also { input.readFully(it) }
}

internal class Request(
    val address: String,
    private val key: String,
    private val openLines: AtomicInteger,
) {
    val answer = CompletableDeferred<suspend (ApplicationCall) -> Unit>()

    fun refuse(
        status: Int,
        retryAfter: String? = null,
    ) = answer.complete { call ->
        if (retryAfter != null) call.response.header(HttpHeaders.RetryAfter, retryAfter)
        call.respond(HttpStatusCode.fromValue(status), "")
    }

    suspend fun accept(
        closeAnswer: Duration? = Duration.ZERO,
        isReading: Boolean = true,
    ): Line {
        val line = CompletableDeferred<Line>()
        answer.complete { it.respond(Upgrade(line, closeAnswer, isReading)) }
        return line.await()
    }

    private inner class Upgrade(
        private val line: CompletableDeferred<Line>,
        private val closeAnswer: Duration?,
        private val isReading: Boolean,
    ) : OutgoingContent.ProtocolUpgrade() {
        private val hash =
            MessageDigest.getInstance("SHA-1").digest((key + HANDSHAKE_ID).encodeToByteArray())
        override val headers =
            headersOf(
                HttpHeaders.Upgrade to listOf("websocket"),
                HttpHeaders.Connection to listOf("Upgrade"),
                HttpHeaders.SecWebSocketAccept to listOf(Base64.encode(hash)),
            )

        override suspend fun upgrade(
            input: ByteReadChannel,
            output: ByteWriteChannel,
            engineContext: CoroutineContext,
            userContext: CoroutineContext,
        ): Job {
            val opened = Line(input, output, closeAnswer, isReading)
            openLines.incrementAndGet()
            line.complete(opened)
            return CoroutineScope(engineContext).launch {
                opened.serve(this)
                openLines.decrementAndGet()
                output.flushAndClose()
            }
        }
    }
}

internal class FakeBinance : AutoCloseable {
    val openLines = AtomicInteger()
    val requests = Channel<Request>(Channel.UNLIMITED)
    private val server =
        embeddedServer(CIO, port = 0, host = "127.0.0.1") {
            intercept(ApplicationCallPipeline.Call) {
                val key = call.request.header(HttpHeaders.SecWebSocketKey).orEmpty()
                val request = Request(call.request.uri, key, openLines)
                requests.send(request)
                request.answer.await()(call)
            }
        }.start()
    lateinit var host: String
        private set

    suspend fun start() =
        apply { host = "127.0.0.1:${server.engine.resolvedConnectors().first().port}" }

    override fun close() = server.stop(0, 0)
}
