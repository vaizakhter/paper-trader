package io.github.vaizakhter.papertrader.price

import kotlinx.coroutines.delay
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

class BinanceSocketTest {
    @Test
    fun `2_8 the server gets the exact address`() =
        socketTest {
            connect()

            assertEquals(STREAM, binance.requests.receive().address)
        }

    @Test
    fun `2_2 Open comes only when a slow server accepts`() =
        socketTest {
            val connection = connect()
            val request = binance.requests.receive()
            delay(300.milliseconds)
            assertTrue(connection.events.tryReceive().isFailure)

            request.accept()

            assertEquals(SocketEvent.Open, connection.events.receive())
        }

    @Test
    fun `B-2 every text arrives once and in order`() =
        socketTest {
            val texts = List(500) { trade(id = "$it") }
            val connection = connect()
            val line = binance.requests.receive().accept()

            line.write(
                texts.map { frame(TEXT, it.encodeToByteArray()) }.reduce {
                    all,
                    next,
                    ->
                    all + next
                },
            )
            line.close()

            assertEquals(
                listOf(SocketEvent.Open) + texts.map { SocketEvent.Text(it) } + SocketEvent.Closed,
                connection.rest(),
            )
        }

    // RFC 6455, 5.4: a ping may come between the frames of a message, and a character may be cut.
    @Test
    fun `2_8 a message in several frames is one text`() =
        socketTest {
            val text = "{\"a\":\"\u20AC\uD83D\uDE00\"}"
            val bytes = text.encodeToByteArray()
            val connection = connect()
            val line = binance.requests.receive().accept()

            line.write(frame(TEXT, bytes.copyOfRange(0, 7), isLast = false))
            line.write(frame(PING, byteArrayOf()))
            line.write(frame(MORE, bytes.copyOfRange(7, 10), isLast = false))
            line.write(frame(MORE, bytes.copyOfRange(10, bytes.size)))
            line.close()

            assertEquals(
                listOf(SocketEvent.Open, SocketEvent.Text(text), SocketEvent.Closed),
                connection.rest(),
            )
        }

    @Test
    fun `2_8 a large text arrives whole`() =
        socketTest {
            val text = "0123456789".repeat(30_000)
            val connection = connect()
            val line = binance.requests.receive().accept()

            line.text(text)
            line.close()

            assertEquals(
                listOf(SocketEvent.Open, SocketEvent.Text(text), SocketEvent.Closed),
                connection.rest(),
            )
        }

    @Test
    fun `2_8 messages to Binance arrive in order`() =
        socketTest {
            val texts = changeIntervalMessages(SYMBOL, "15m", "1h", firstId = 1)
            connect(neverEnding(*texts.toTypedArray()))

            val line = binance.requests.receive().accept()

            assertEquals(Received(TEXT, texts[0]), line.received.receive())
            assertEquals(Received(TEXT, texts[1]), line.received.receive())
        }

    @Test
    fun `2_8 a ping is answered with a pong with the same content`() =
        socketTest {
            val connection = connect()
            val line = binance.requests.receive().accept()

            line.write(frame(PING, "1798727400000".encodeToByteArray()))

            assertEquals(Received(PONG, "1798727400000"), line.received.receive())
            line.close()
            assertEquals(listOf(SocketEvent.Open, SocketEvent.Closed), connection.rest())
        }

    // 2.2: the 10 s of silence are counted by `Timeout`, not by the socket.
    @Test
    fun `2_2 a silent connection stays open`() =
        socketTest {
            val connection = connect()
            val line = binance.requests.receive().accept()
            assertEquals(SocketEvent.Open, connection.events.receive())

            delay(500.milliseconds)

            assertTrue(connection.events.tryReceive().isFailure)
            line.text("{}")
            assertEquals(SocketEvent.Text("{}"), connection.events.receive())
        }
}
