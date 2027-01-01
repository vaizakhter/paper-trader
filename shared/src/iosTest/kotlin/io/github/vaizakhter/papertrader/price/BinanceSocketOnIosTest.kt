package io.github.vaizakhter.papertrader.price

import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIsNot
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

// The same rules as on the JVM, because iOS has its own WebSocket.
class BinanceSocketOnIosTest {
    @Test
    fun `L-20 a refusal keeps its status and Retry-After`() =
        localTest {
            for ((status, retryAfter) in listOf(429 to 120, 418 to 259_200, 429 to 1)) {
                val events = scope.async { connect().toList() }

                lines.receive().refuse(status, "Retry-After: $retryAfter")

                assertEquals(
                    listOf<SocketEvent>(SocketEvent.Refused(status, retryAfter.seconds)),
                    events.await(),
                )
            }
        }

    @Test
    fun `LT-8 a refusal without Retry-After is Refused with the status`() =
        localTest {
            for (status in listOf(403, 418, 429, 451, 500, 503, 200, 401, 404)) {
                val events = scope.async { connect().toList() }

                lines.receive().refuse(status)

                assertEquals(
                    listOf<SocketEvent>(SocketEvent.Refused(status, retryAfter = null)),
                    events.await(),
                )
            }
        }

    @Test
    fun `L-17 a redirect is Refused and not followed`() =
        localTest {
            val events = scope.async { connect().toList() }

            lines.receive().refuse(302, "Location: /other")

            assertEquals(
                listOf<SocketEvent>(SocketEvent.Refused(302, retryAfter = null)),
                events.await(),
            )
            assertTrue(lines.tryReceive().isFailure)
        }

    @Test
    fun `L-20 a drop after a refusal is Closed and not the old refusal`() =
        localTest {
            val refused = scope.async { connect().toList() }
            lines.receive().refuse(429, "Retry-After: 120")
            refused.await()
            val events = scope.async { connect().toList() }

            // iOS may ask again by itself when the line drops before any answer.
            scope.launch { for (line in lines) line.drop() }

            assertEquals(listOf<SocketEvent>(SocketEvent.Closed), events.await())
        }

    // Our delegate sits between iOS and Ktor for every kind of request.
    @Test
    fun `L-20 a normal request after a refusal still gets its answer`() =
        localTest {
            val refused = scope.async { connect().toList() }
            lines.receive().refuse(429)
            refused.await()
            val answer = scope.async { client.get("http://127.0.0.1:$port/").bodyAsText() }

            lines.receive().refuse(200, body = "[]")

            assertEquals("[]", answer.await())
        }

    @Test
    fun `L-20 a dropped normal request does not get the refusal of the socket`() =
        localTest {
            val refused = scope.async { connect().toList() }
            lines.receive().refuse(429)
            refused.await()
            scope.launch { for (line in lines) line.drop() }

            val error = assertFailsWith<Exception> { client.get("http://127.0.0.1:$port/") }

            assertIsNot<RefusedException>(error)
        }

    @Test
    fun `LT-8 texts arrive in order and every end is one Closed`() =
        localTest {
            val ends: List<suspend (LocalLine) -> Unit> = listOf({ it.close() }, { it.drop() })
            for (end in ends) {
                val events = scope.async { connect(neverEnding("{}")).toList() }
                val line = lines.receive()
                line.accept()
                assertEquals(TEXT to "{}", line.read())

                line.text("1")
                line.write(BINARY, byteArrayOf(0, -1))
                line.text("2")
                end(line)

                assertEquals(
                    listOf(
                        SocketEvent.Open,
                        SocketEvent.Text("1"),
                        SocketEvent.Text(""),
                        SocketEvent.Text("2"),
                        SocketEvent.Closed,
                    ),
                    events.await(),
                )
            }
        }

    @Test
    fun `LT-8 a drop right after the handshake is Closed and not Refused`() =
        localTest {
            repeat(50) {
                val events = scope.async { connect().toList() }

                lines.receive().apply { accept() }.drop()

                assertEquals(SocketEvent.Closed, events.await().last())
            }
        }

    // iOS may ask again by itself when the line drops.
    @Test
    fun `LT-8 a 101 that does not open the connection is Closed and not Refused`() =
        localTest {
            val events = scope.async { connect().toList() }

            scope.launch { for (line in lines) line.refuse(101) }

            assertEquals(listOf<SocketEvent>(SocketEvent.Closed), events.await())
        }

    @Test
    fun `2_8 a ping is answered with a pong with the same content`() =
        localTest {
            scope.launch { connect().collect {} }
            val line = lines.receive()
            line.accept()

            line.write(PING, "1798727400000".encodeToByteArray())

            assertEquals(PONG to "1798727400000", line.read())
        }

    @Test
    fun `L-15 cancelling sends a close and ends the connection`() =
        localTest {
            val events = Channel<SocketEvent>(Channel.UNLIMITED)
            val job = scope.launch { connect().collect { events.send(it) } }
            val line = lines.receive()
            line.accept()
            assertEquals(SocketEvent.Open, events.receive())
            val answer =
                scope.async {
                    line.read().also { line.close() }
                }

            val time = measureTime { job.cancelAndJoin() }

            assertTrue(time < 1_500.milliseconds, "$time")
            assertEquals(CLOSE, answer.await().first)
            line.untilEnded()
        }

    @Test
    fun `L-15 a close without an answer ends within 2 s`() =
        localTest {
            val events = Channel<SocketEvent>(Channel.UNLIMITED)
            val job = scope.launch { connect().collect { events.send(it) } }
            val line = lines.receive()
            line.accept()
            assertEquals(SocketEvent.Open, events.receive())

            val time = measureTime { job.cancelAndJoin() }

            assertTrue(time < 3.seconds, "$time")
            line.untilEnded()
        }

    @Test
    fun `L-15 cancelling a handshake without an answer ends the connection`() =
        localTest {
            val job = scope.launch { connect().collect {} }
            val line = lines.receive()

            val time = measureTime { job.cancelAndJoin() }

            assertTrue(time < 3.seconds, "$time")
            line.untilEnded()
        }
}
