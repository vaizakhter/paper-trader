package io.github.vaizakhter.papertrader.price

import io.github.vaizakhter.papertrader.money.Price
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

// "51020.36000000" in the sample message.
private val PRICE = Price(5_102_036)

@OptIn(ExperimentalCoroutinesApi::class)
private class LiveSetup(
    private val sockets: SocketSetup,
    val backup: FakeBinance,
) {
    val main = sockets.binance
    private val time = TestCoroutineScheduler()
    private var lastTradeId = 0

    // 2.8: the two hosts.
    private val localSocket =
        object : Socket {
            override fun connect(
                address: String,
                send: Flow<String>,
            ) = sockets.socket.connect(
                address
                    .replace("wss://data-stream.binance.vision/", "ws://${main.host}/")
                    .replace("wss://stream.binance.com:9443/", "ws://${backup.host}/"),
                send,
            )
        }

    // L-17: the shortest random wait is none.
    private val noWait =
        object : Random() {
            override fun nextBits(bitCount: Int) = 0
        }

    val livePrice =
        LivePrice(
            localSocket,
            object : Network {
                override val online = MutableStateFlow(true)
            },
            time.timeSource,
            StandardTestDispatcher(time),
            noWait,
            SYMBOL,
        )

    init {
        sockets.scope.launch {
            while (true) {
                time.runCurrent()
                delay(1.milliseconds)
            }
        }
    }

    suspend fun pass(duration: Duration) {
        time.advanceTimeBy(duration)
        time.runCurrent()
        delay(50.milliseconds)
    }

    suspend fun Line.becomeLive() {
        text(trade(id = "${++lastTradeId}"))
        eventually { livePrice.takePrice() == PRICE }
    }

    suspend fun isBlocked() = eventually { livePrice.takePrice() == null }
}

private fun liveTest(body: suspend LiveSetup.() -> Unit) =
    FakeBinance().use { backup ->
        socketTest {
            val setup = LiveSetup(this, backup.start())
            setup.livePrice.enterForeground()
            setup.body()
            setup.livePrice.enterBackground()
            eventually { binance.openLines.get() + backup.openLines.get() == 0 }
        }
    }

class LivePriceSocketTest {
    private val losses: Map<String, suspend (Line) -> Unit> =
        mapOf(
            "close" to { it.close() },
            "drop" to { it.drop() },
            "drop in the middle of a message" to {
                val message = frame(TEXT, trade(id = "99").encodeToByteArray())
                it.write(message.copyOf(message.size / 2))
                it.drop()
            },
            "shutdown" to { it.text(SHUTDOWN) },
            "rejected subscribe" to { it.text(ERROR_REPLY) },
        )

    @Test
    fun `L-5 a lost connection blocks and the next one is Live again`() =
        losses.forEach { (name, lose) ->
            liveTest {
                val line = main.requests.receive().accept()
                line.becomeLive()

                lose(line)

                isBlocked()
                val next = main.requests.receive().accept()
                line.ended.await()
                next.becomeLive()
                assertEquals(1, main.openLines.get(), name)
            }
        }

    // 2.2: `Timeout` is 10 s, and a close without an answer is cut off after 2 s (the design).
    @Test
    fun `L-5 a frozen server blocks after 10 s and the next connection is Live again`() =
        liveTest {
            val frozen = main.requests.receive().accept(closeAnswer = null)
            frozen.becomeLive()
            pass(9.seconds)
            assertEquals(PRICE, livePrice.takePrice())

            pass(1.seconds)

            isBlocked()
            eventually { frozen.wasAskedToClose }
            assertTrue(
                main.requests.tryReceive().isFailure,
                "L-15: the old connection is still open",
            )
            pass(2.seconds)
            main.requests
                .receive()
                .accept()
                .becomeLive()
            frozen.ended.await()
        }

    @Test
    fun `L-20 a 429 sends nothing until its wait ends`() =
        liveTest {
            main.requests.receive().refuse(429, "3")
            delay(200.milliseconds)
            pass(2_900.milliseconds)
            delay(200.milliseconds)
            assertTrue(
                main.requests.tryReceive().isFailure && backup.requests.tryReceive().isFailure,
            )

            pass(200.milliseconds)

            main.requests
                .receive()
                .accept()
                .becomeLive()
        }

    @Test
    fun `L-21 after 3 failures the backup host is Live`() =
        liveTest {
            main.requests.receive().refuse(403)
            main.requests.receive().refuse(503)
            main.requests
                .receive()
                .accept()
                .drop()

            val request = backup.requests.receive()

            assertEquals(STREAM, request.address)
            request.accept().becomeLive()
            assertTrue(main.requests.tryReceive().isFailure)
        }

    // 2.5, case 16, and 2.8: the two messages.
    @Test
    fun `2_8 a new interval is asked for on the same connection`() =
        liveTest {
            val line = main.requests.receive().accept()
            line.becomeLive()

            livePrice.changeInterval("1h")

            assertEquals(
                """{"method":"UNSUBSCRIBE","params":["btcusdt@kline_15m"],"id":1}""",
                line.received.receive().text,
            )
            assertEquals(
                """{"method":"SUBSCRIBE","params":["btcusdt@kline_1h"],"id":2}""",
                line.received.receive().text,
            )
            assertEquals(PRICE, livePrice.takePrice())
        }
}
