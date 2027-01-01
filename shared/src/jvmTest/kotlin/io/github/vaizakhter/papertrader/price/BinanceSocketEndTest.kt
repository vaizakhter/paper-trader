package io.github.vaizakhter.papertrader.price

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import java.net.ServerSocket
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class BinanceSocketEndTest {
    private val half = "{\"half\":".encodeToByteArray()

    private val ends: Map<String, suspend (Line) -> Unit> =
        mapOf(
            "close" to { it.close() },
            "close without a reason" to { it.write(frame(CLOSE, byteArrayOf())) },
            "drop" to { it.drop() },
            "drop in the middle of a frame" to {
                it.write(frame(TEXT, half).dropLast(1).toByteArray())
                it.drop()
            },
            "drop between two frames of a message" to {
                it.write(frame(TEXT, half, isLast = false))
                it.drop()
            },
            "close between two frames of a message" to {
                it.write(frame(TEXT, half, isLast = false))
                it.close()
            },
            "bytes that are no frame" to {
                it.write(ByteArray(20) { -1 })
                it.drop()
            },
        )

    // L-17 counts each failure, so an end that comes twice or never is wrong.
    @Test
    fun `LT-8 every end of a connection is one Closed`() =
        ends.forEach { (name, end) ->
            socketTest {
                val connection = connect()
                val line = binance.requests.receive().accept()
                line.text("{}")

                end(line)

                assertEquals(
                    listOf(SocketEvent.Open, SocketEvent.Text("{}"), SocketEvent.Closed),
                    connection.rest(),
                    name,
                )
                assertFalse(isSending, name)
            }
        }

    @Test
    fun `LT-8 a server that answers no handshake is one Closed`() {
        val nobody = ServerSocket(0).use { it.localPort }
        val addresses: Map<String, (FakeBinance) -> String> =
            mapOf(
                "nobody listens" to { "ws://127.0.0.1:$nobody$STREAM" },
                "no TLS" to { "wss://${it.host}$STREAM" },
            )
        addresses.forEach { (name, address) ->
            socketTest {
                val connection = connect(address = address(binance))

                assertEquals(listOf<SocketEvent>(SocketEvent.Closed), connection.rest(), name)
            }
        }
    }

    @Test
    fun `LT-8 a drop during the handshake is one Closed`() =
        ServerSocket(0).use { server ->
            socketTest {
                val connection = connect(address = "ws://127.0.0.1:${server.localPort}$STREAM")

                withContext(Dispatchers.IO) { server.accept().close() }

                assertEquals(listOf<SocketEvent>(SocketEvent.Closed), connection.rest())
            }
        }

    @Test
    fun `LT-8 a drop while the app sends is one Closed`() =
        socketTest {
            val connection =
                connect(
                    flow {
                        while (true) {
                            emit("{}")
                            yield()
                        }
                    },
                )
            val line = binance.requests.receive().accept()
            line.received.receive()

            line.drop()

            assertEquals(listOf(SocketEvent.Open, SocketEvent.Closed), connection.rest())
        }

    // The specs do not say what a binary message means, only that the connection has one end.
    @Test
    fun `LT-8 a binary message does not break the one end`() =
        socketTest {
            val connection = connect()
            val line = binance.requests.receive().accept()

            line.write(frame(BINARY, byteArrayOf(0, -1, 2)))
            line.close()

            val events = connection.rest()
            assertEquals(SocketEvent.Open, events.first())
            assertEquals(SocketEvent.Closed, events.last())
            assertEquals(1, events.count { it == SocketEvent.Closed })
        }

    @Test
    fun `LT-8 403, 418, 429, 451 and 5xx are Refused with the status`() =
        socketTest {
            for (status in listOf(403, 418, 429, 451, 500, 503)) {
                val connection = connect()

                binance.requests.receive().refuse(status)

                assertEquals(
                    listOf<SocketEvent>(SocketEvent.Refused(status, retryAfter = null)),
                    connection.rest(),
                )
            }
        }

    @Test
    fun `L-20 Retry-After is read in seconds`() =
        socketTest {
            for ((status, seconds) in listOf(429 to 1, 429 to 120, 418 to 259_200)) {
                val connection = connect()

                binance.requests.receive().refuse(status, "$seconds")

                assertEquals(
                    listOf<SocketEvent>(SocketEvent.Refused(status, seconds.seconds)),
                    connection.rest(),
                )
            }
        }

    // L-20: 60 s if Binance does not say, or says less than 1 s.
    @Test
    fun `L-20 a Retry-After of 0, below 0 or without a number waits 60 s`() =
        socketTest {
            for (retryAfter in listOf("0", "-5", "soon", "")) {
                val connection = connect()

                binance.requests.receive().refuse(429, retryAfter)

                val refused = assertIs<SocketEvent.Refused>(connection.rest().single())
                assertEquals(60.seconds, askedToWait(refused), "'$retryAfter'")
            }
        }

    // The specs do not say how long these wait, only that 429 is never a normal failure (L-20).
    @Test
    fun `L-20 a Retry-After that is a date or too long is still a 429`() =
        socketTest {
            val date = "Fri, 01 Jan 2027 00:00:00 GMT"
            for (retryAfter in listOf(date, "99999999999999999999")) {
                val connection = connect()

                binance.requests.receive().refuse(429, retryAfter)

                val refused = assertIs<SocketEvent.Refused>(connection.rest().single())
                assertEquals(429, refused.status, retryAfter)
            }
        }

    @Test
    fun `LT-8 every other reply than an open socket is one end`() =
        socketTest {
            for (status in listOf(200, 204, 302, 400, 401, 404)) {
                val connection = connect()

                binance.requests.receive().refuse(status)

                val end = connection.rest().single()
                assertTrue(end is SocketEvent.Refused || end == SocketEvent.Closed, "$status")
            }
        }
}
