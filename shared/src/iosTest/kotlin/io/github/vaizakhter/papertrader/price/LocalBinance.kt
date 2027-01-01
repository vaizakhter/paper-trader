package io.github.vaizakhter.papertrader.price

import io.ktor.client.HttpClient
import io.ktor.http.websocket.websocketServerAccept
import io.ktor.network.selector.SelectorManager
import io.ktor.network.sockets.InetSocketAddress
import io.ktor.network.sockets.Socket
import io.ktor.network.sockets.aSocket
import io.ktor.network.sockets.openReadChannel
import io.ktor.network.sockets.openWriteChannel
import io.ktor.utils.io.readByte
import io.ktor.utils.io.readByteArray
import io.ktor.utils.io.readLine
import io.ktor.utils.io.writeByteArray
import io.ktor.utils.io.writeStringUtf8
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.io.IOException
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

// RFC 6455, 5.2.
internal const val TEXT = 1
internal const val BINARY = 2
internal const val CLOSE = 8
internal const val PING = 9
internal const val PONG = 10
private const val LAST = 0x80
private const val LENGTH = 0x7F

// Only for content under 126 bytes, whose length fits in one byte.
internal class LocalLine(
    private val socket: Socket,
) {
    private val input = socket.openReadChannel()
    private val output = socket.openWriteChannel()
    private val head = mutableListOf<String>()

    suspend fun readHead() {
        while (true) head += input.readLine()?.ifEmpty { null } ?: return
    }

    suspend fun refuse(
        status: Int,
        vararg headers: String,
        body: String = "",
    ) {
        val lines =
            listOf("HTTP/1.1 $status X", "Content-Length: ${body.length}", "Connection: close")
        output.writeStringUtf8((lines + headers + "" + body).joinToString("\r\n"))
        drop()
    }

    suspend fun accept() {
        val key = head.first { it.startsWith("Sec-WebSocket-Key: ") }.substringAfter(": ")
        output.writeStringUtf8(
            "HTTP/1.1 101 X\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n" +
                "Sec-WebSocket-Accept: ${websocketServerAccept(key)}\r\n\r\n",
        )
        output.flush()
    }

    suspend fun write(
        kind: Int,
        content: ByteArray,
    ) {
        output.writeByteArray(byteArrayOf((LAST or kind).toByte(), content.size.toByte()) + content)
        output.flush()
    }

    suspend fun text(text: String) = write(TEXT, text.encodeToByteArray())

    suspend fun close() = write(CLOSE, byteArrayOf(0x03, 0xE8.toByte()))

    suspend fun read(): Pair<Int, String> {
        val kind = input.readByte().toInt() and 0x0F
        val content = input.readByteArray((input.readByte().toInt() and LENGTH) + 4)
        val mask = content.copyOf(4)
        val bytes =
            ByteArray(content.size - 4) { i ->
                (content[i + 4].toInt() xor mask[i % 4].toInt()).toByte()
            }
        return kind to bytes.decodeToString()
    }

    suspend fun drop() {
        output.flushAndClose()
        socket.close()
    }

    suspend fun untilEnded() {
        try {
            while (true) {
                write(PONG, byteArrayOf())
                delay(10.milliseconds)
            }
        } catch (_: IOException) {
            return
        }
    }
}

internal class LocalSetup(
    val scope: CoroutineScope,
    val lines: Channel<LocalLine>,
    val port: Int,
    val client: HttpClient,
) {
    val socket = BinanceSocket(client)

    fun neverEnding(vararg texts: String): Flow<String> =
        flow {
            texts.forEach { emit(it) }
            awaitCancellation()
        }

    fun connect(send: Flow<String> = neverEnding()) =
        socket.connect("ws://127.0.0.1:$port/stream", send)
}

internal fun localTest(body: suspend LocalSetup.() -> Unit) =
    runBlocking {
        val scope = CoroutineScope(Dispatchers.Default)
        val selector = SelectorManager(Dispatchers.Default)
        val server = aSocket(selector).tcp().bind("127.0.0.1", 0)
        val client = createBinanceClient()
        val lines = Channel<LocalLine>(Channel.UNLIMITED)
        scope.launch {
            while (true) lines.send(LocalLine(server.accept()).also { it.readHead() })
        }
        val port = (server.localAddress as InetSocketAddress).port
        try {
            val test = scope.async { LocalSetup(scope, lines, port, client).body() }
            withTimeout(10.seconds) { test.await() }
        } finally {
            scope.cancel()
            client.close()
            server.close()
            selector.close()
        }
    }
