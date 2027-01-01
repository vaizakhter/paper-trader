package io.github.vaizakhter.papertrader.price

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.websocket.WebSockets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assume.assumeTrue
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

// N-5 and L-3: a first price within 10 s. The same limit holds for the candle and the answers.
private val LONGEST_ANSWER = 10.seconds

class RealBinanceTest {
    @Test
    fun `LT-10 the main host sends what the app can read`() = askBinance(onBackup = false)

    @Test
    fun `LT-10 the backup host sends what the app can read`() = askBinance(onBackup = true)

    // V-6: the same check against the fake server.
    @Test
    fun `LT-10 the check passes on the messages recorded from Binance`() =
        socketTest {
            scope.launch {
                val line = binance.requests.receive().accept()
                line.text(trade())
                line.text(candle("15m"))
                repeat(2) {
                    line.received.receive()
                    line.text(SUCCESS_REPLY)
                }
                line.text(candle("1h"))
            }

            scope.checkConversation(socket, "ws://${binance.host}$STREAM")
        }

    private fun askBinance(onBackup: Boolean) {
        // R-11: CI never calls the real Binance.
        assumeTrue(System.getenv("REAL_BINANCE") == "true")
        HttpClient(CIO) { install(WebSockets) }.use { client ->
            runBlocking {
                checkConversation(
                    BinanceSocket(client),
                    streamAddress(SYMBOL, "15m", onBackup),
                )
            }
        }
    }

    private suspend fun CoroutineScope.checkConversation(
        socket: Socket,
        address: String,
    ) {
        val requests = Channel<String>(Channel.UNLIMITED)
        val connection = Connection(this, socket.connect(address, requests.receiveAsFlow()))

        connection.readUntil("a good price and a 15m candle") { seen ->
            seen.any { it is PriceMessage.GoodPrice } && seen.hasCandle("15m")
        }
        changeIntervalMessages(SYMBOL, "15m", "1h", firstId = 1).forEach { requests.send(it) }
        connection.readUntil("two replies and a 1h candle") { seen ->
            seen.count { it == PriceMessage.Reply } == 2 && seen.hasCandle("1h")
        }

        connection.job.cancelAndJoin()
    }

    private suspend fun Connection.readUntil(
        expected: String,
        isDone: (List<PriceMessage>) -> Boolean,
    ) {
        val seen = mutableListOf<PriceMessage>()
        val inTime =
            withTimeoutOrNull(LONGEST_ANSWER) {
                while (!isDone(seen)) {
                    val event = events.receive()
                    if (event == SocketEvent.Open) continue
                    assertTrue(event is SocketEvent.Text, "Binance ended it: $event")
                    val message = readPriceMessage(event.text, SYMBOL)
                    assertTrue(message !in UNREADABLE, "$message: ${event.text}")
                    seen += message
                }
            }
        assertNotNull(inTime, "No $expected in $LONGEST_ANSWER, only $seen")
    }

    private fun List<PriceMessage>.hasCandle(interval: String) =
        any { it is PriceMessage.Candle && it.update.interval == interval }

    private companion object {
        val UNREADABLE =
            setOf(PriceMessage.BadPrice, PriceMessage.BrokenCandle, PriceMessage.Lost)
    }
}
