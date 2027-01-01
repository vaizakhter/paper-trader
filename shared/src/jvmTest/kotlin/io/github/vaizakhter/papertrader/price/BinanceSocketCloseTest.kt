package io.github.vaizakhter.papertrader.price

import com.sun.management.UnixOperatingSystemMXBean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.lang.management.ManagementFactory
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

class BinanceSocketCloseTest {
    // `Socket` in the design: cancelling closes the connection fully before it returns.
    @Test
    fun `L-15 cancelling waits until the server has answered the close`() =
        socketTest {
            val connection = connect()
            val line = binance.requests.receive().accept(closeAnswer = 500.milliseconds)
            assertEquals(SocketEvent.Open, connection.events.receive())

            val time = measureTime { connection.job.cancelAndJoin() }

            assertTrue(time in 450.milliseconds..1_500.milliseconds, "$time")
            assertEquals(CLOSE, line.received.receive().kind)
            assertTrue(connection.events.tryReceive().isClosed)
            line.ended.await()
        }

    // `BinanceSocket` in the design: closing takes at most 2 s, then it is cut off.
    @Test
    fun `L-15 a close without an answer is cut off after 2 s`() =
        socketTest {
            val connection = connect()
            val line = binance.requests.receive().accept(closeAnswer = null)
            assertEquals(SocketEvent.Open, connection.events.receive())

            val time = measureTime { connection.job.cancelAndJoin() }

            assertTrue(time in 1_900.milliseconds..3.seconds, "$time")
            assertTrue(line.wasAskedToClose)
            line.ended.await()
        }

    @Test
    fun `L-15 cancelling a handshake without an answer closes the connection`() =
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            socketTest {
                val connection = connect(address = "ws://127.0.0.1:${server.localPort}$STREAM")
                withContext(Dispatchers.IO) { server.accept() }.use { line ->
                    line.soTimeout = 5_000
                    val input = line.getInputStream().buffered()
                    while (input.read() != '\n'.code) continue

                    val time = measureTime { connection.job.cancelAndJoin() }

                    assertTrue(time < 3.seconds, "$time")
                    withContext(Dispatchers.IO) { while (input.read() != -1) continue }
                }
            }
        }

    private val uses: List<suspend SocketSetup.() -> Unit> =
        listOf(
            {
                val connection = connect()
                binance.requests.receive().accept()
                connection.events.receive()
                connection.job.cancelAndJoin()
            },
            {
                val connection = connect()
                val request = binance.requests.receive()
                scope.launch { request.accept() }
                connection.job.cancelAndJoin()
            },
            {
                val connection = connect()
                binance.requests
                    .receive()
                    .accept()
                    .close()
                connection.rest()
            },
            {
                val connection = connect()
                binance.requests
                    .receive()
                    .accept()
                    .drop()
                connection.rest()
            },
            {
                val connection = connect()
                binance.requests.receive().refuse(503)
                connection.rest()
            },
        )

    private fun openFiles() =
        assertIs<UnixOperatingSystemMXBean>(ManagementFactory.getOperatingSystemMXBean())
            .openFileDescriptorCount

    // Both ends of a connection are in this process, so one left open is two files.
    @Test
    fun `L-15 after 100 connections nothing is open`() =
        socketTest {
            uses.forEach { it() }
            eventually { binance.openLines.get() == 0 }
            val before = openFiles()

            repeat(100) { uses[it % uses.size]() }

            val areClosed =
                withTimeoutOrNull(3.seconds) {
                    eventually { binance.openLines.get() == 0 && openFiles() <= before + 10 }
                }
            val open = "${binance.openLines.get()} lines, ${openFiles() - before} more files"
            assertNotNull(areClosed, open)
        }

    @Test
    fun `L-15 a reader that stops by itself closes the connection`() =
        socketTest {
            val events = socket.connect("ws://${binance.host}$STREAM", neverEnding())
            val first = scope.async { events.first() }

            val line = binance.requests.receive().accept()

            assertEquals(SocketEvent.Open, first.await())

            line.ended.await()
        }
}
