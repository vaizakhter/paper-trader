package io.github.vaizakhter.papertrader.chart

import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.price.BinanceSocket
import io.github.vaizakhter.papertrader.price.ERROR_REPLY
import io.github.vaizakhter.papertrader.price.FakeBinance
import io.github.vaizakhter.papertrader.price.Line
import io.github.vaizakhter.papertrader.price.LivePrice
import io.github.vaizakhter.papertrader.price.PING
import io.github.vaizakhter.papertrader.price.PriceState
import io.github.vaizakhter.papertrader.price.SHUTDOWN
import io.github.vaizakhter.papertrader.price.Socket
import io.github.vaizakhter.papertrader.price.SocketEvent
import io.github.vaizakhter.papertrader.price.TEXT
import io.github.vaizakhter.papertrader.price.candle
import io.github.vaizakhter.papertrader.price.frame
import io.github.vaizakhter.papertrader.price.trade
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.server.response.respondText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.withTimeout
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private val PRICE = Price(5_102_036)
private val LATER_PRICE = Price(5_103_036)

private object NoWait : Random() {
    override fun nextBits(bitCount: Int) = 0
}

private object LongestWait : Random() {
    override fun nextBits(bitCount: Int) = 0

    override fun nextLong(until: Long): Long = until - 1
}

@OptIn(ExperimentalCoroutinesApi::class)
private class MarketSetup(
    val scope: CoroutineScope,
    val main: FakeBinance,
    val backup: FakeBinance,
    client: HttpClient,
) {
    val scheduler = TestCoroutineScheduler()
    private val tickLock = Mutex()
    val network = TestNetwork()
    val store = TestStore()
    val clock = TestClock()
    private val socket = BinanceSocket(client)
    private val localSocket =
        object : Socket {
            override fun connect(
                address: String,
                send: kotlinx.coroutines.flow.Flow<String>,
            ): kotlinx.coroutines.flow.Flow<SocketEvent> =
                socket.connect(
                    address
                        .replace("wss://data-stream.binance.vision/", "ws://${main.host}/")
                        .replace("wss://stream.binance.com:9443/", "ws://${backup.host}/"),
                    send,
                )
        }
    private val realSource = BinanceCandleSource(client)
    private val localSource =
        object : CandleSource {
            override suspend fun get(address: String): CandleReply =
                realSource.get(
                    address
                        .replace("https://data-api.binance.vision", "http://${main.host}")
                        .replace("https://api.binance.com", "http://${backup.host}"),
                )
        }
    val livePrice =
        LivePrice(
            socket = localSocket,
            network = network,
            time = scheduler.timeSource,
            dispatcher = StandardTestDispatcher(scheduler),
            random = NoWait,
            symbol = "btcusdt",
        )
    val chart =
        ChartData(
            source = localSource,
            store = store,
            price = LivePriceLink(livePrice),
            network = network,
            dispatcher = StandardTestDispatcher(scheduler),
            clock = clock,
            random = LongestWait,
            symbol = "btcusdt",
        )

    init {
        scope.launch {
            while (true) {
                tickLock.withLock {
                    scheduler.runCurrent()
                    scheduler.advanceTimeBy(1.milliseconds)
                }
                delay(1.milliseconds)
            }
        }
    }

    suspend fun pass(time: Duration) {
        tickLock.withLock {
            scheduler.advanceTimeBy(time)
            scheduler.runCurrent()
        }
        delay(50.milliseconds)
    }

    suspend fun await(condition: suspend () -> Boolean) {
        withTimeout(10.seconds) {
            while (!condition()) delay(10.milliseconds)
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
private fun marketTest(body: suspend MarketSetup.() -> Unit) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))
    val main = FakeBinance()
    val backup = FakeBinance()
    val client = HttpClient(CIO) { install(WebSockets) }
    try {
        val test = scope.async { MarketSetup(scope, main.start(), backup.start(), client).body() }
        runBlocking { withTimeout(40.seconds) { test.await() } }
    } finally {
        scope.cancel()
        client.close()
        main.close()
        backup.close()
    }
}

class MarketFaultsTest {
    private class Fault(
        val name: String,
        val reconnects: Boolean,
        val action: suspend MarketSetup.(Line) -> Unit,
    )

    private val lineFaults =
        listOf(
            Fault("close", true) { line -> line.close() },
            Fault("drop", true) { line -> line.drop() },
            Fault("drop in the middle of a message", true) { line ->
                val message = frame(TEXT, trade(id = "91").encodeToByteArray())
                line.write(message.copyOf(message.size / 2))
                line.drop()
            },
            Fault("403", true) { line ->
                line.drop()
                main.requests.receive().refuse(403)
            },
            Fault("418", true) { line ->
                line.drop()
                main.requests.receive().refuse(418, "2")
                pass(2.seconds)
            },
            Fault("429", true) { line ->
                line.drop()
                main.requests.receive().refuse(429, "2")
                pass(2.seconds)
            },
            Fault("451", true) { line ->
                line.drop()
                main.requests.receive().refuse(451)
            },
            Fault("503", true) { line ->
                line.drop()
                main.requests.receive().refuse(503)
            },
            Fault("shutdown", true) { line -> line.text(SHUTDOWN) },
            Fault("rejected subscribe", true) { line -> line.text(ERROR_REPLY) },
            Fault("frozen", true) { _ ->
                pass(10.seconds)
                pass(2.seconds)
            },
            Fault("ping", false) { line -> line.write(frame(PING, byteArrayOf())) },
        )

    // LT-8 faults and T-8: the live price and the chart recover together.
    @Test
    fun `T-8 every connection fault recovers with live price and candles`() {
        for (fault in lineFaults) {
            marketTest {
                val firstText = klinesText(300, 15, firstPrice = 5_000_000L)
                chart.show()
                val firstRest = main.requests.receive()
                assertEquals(
                    "/api/v3/klines?symbol=BTCUSDT&interval=15m&limit=300",
                    firstRest.address,
                    fault.name,
                )
                firstRest.answer.complete { call -> call.respondText(firstText) }
                await { chart.state.value == ChartState.Ready }
                assertEquals(parsedCandles(firstText, "15m"), chart.candles.value, fault.name)

                livePrice.enterForeground()
                val firstSocket = main.requests.receive()
                assertTrue(firstSocket.address.startsWith("/stream?"), fault.name)
                val line = firstSocket.accept()
                line.text(trade(id = "100"))
                await { livePrice.state.value is PriceState.Live && livePrice.takePrice() == PRICE }

                fault.action(this, line)

                val nextLine =
                    if (fault.reconnects) {
                        main.requests.receive().accept()
                    } else {
                        line
                    }
                nextLine.text(
                    if (fault.name == "ping") {
                        trade(price = "\"51030.36000000\"", id = "101")
                    } else {
                        trade(id = "102")
                    },
                )
                await {
                    livePrice.state.value is PriceState.Live &&
                        livePrice.takePrice() == if (fault.name == "ping") LATER_PRICE else PRICE
                }

                nextLine.text(candle(interval = "15m", changes = mapOf("h" to "\"40000.00\"")))
                val reload = main.requests.receive()
                assertTrue(reload.address.startsWith("/api/v3/klines?"), fault.name)
                val nextText = klinesText(300, 15, firstPrice = 5_200_000L)
                reload.answer.complete { call -> call.respondText(nextText) }
                await {
                    chart.state.value == ChartState.Ready &&
                        chart.candles.value == parsedCandles(nextText, "15m")
                }
            }
        }
    }

    // T-8: REST faults, timeouts, the shared wait, the price burst and a frozen socket.
    @Test
    fun `T-8 REST faults and freezes recover end to end`() =
        marketTest {
            val first = klinesText(300, 15, firstPrice = 5_000_000L)
            chart.show()
            val firstRest = main.requests.receive()
            firstRest.answer.complete { call -> call.respondText(first) }
            await { chart.state.value == ChartState.Ready }
            val firstCandles = parsedCandles(first, "15m")
            assertEquals(firstCandles, chart.candles.value)

            livePrice.enterForeground()
            val firstSocket = main.requests.receive()
            val line = firstSocket.accept()
            line.text(trade(id = "100"))
            await { livePrice.state.value is PriceState.Live && livePrice.takePrice() == PRICE }

            line.text(candle(interval = "15m", changes = mapOf("h" to "\"40000.00\"")))
            val bad = main.requests.receive()
            bad.answer.complete { call -> call.respondText("not json") }
            await { chart.state.value == ChartState.Outdated }
            assertEquals(firstCandles, chart.candles.value)

            line.text(trade(id = "110"))
            pass(1.seconds)
            val failing = main.requests.receive()
            failing.refuse(503)
            line.text(trade(id = "111"))
            pass(2.seconds)
            val limited = main.requests.receive()
            limited.refuse(429, "3")
            line.text(trade(id = "112"))
            pass(2.seconds)
            assertTrue(
                main.requests.tryReceive().isFailure,
                "L-20: a candle request was sent during the wait",
            )
            line.text(trade(id = "113"))
            pass(1.seconds)
            val secondRest = main.requests.receive()
            val second = klinesText(300, 15, firstPrice = 5_100_000L)
            secondRest.answer.complete { call -> call.respondText(second) }
            await {
                chart.state.value == ChartState.Ready &&
                    chart.candles.value == parsedCandles(second, "15m")
            }

            line.text(trade(id = "150"))
            line.text(candle(interval = "15m", changes = mapOf("h" to "\"40000.00\"")))
            main.requests.receive()
            pass(5.seconds)
            line.text(trade(id = "151"))
            pass(1.milliseconds)
            pass(5.seconds)
            await { chart.state.value == ChartState.Outdated }
            pass(1.seconds)
            val recovered = main.requests.receive()
            val third = klinesText(300, 15, firstPrice = 5_200_000L)
            recovered.answer.complete { call -> call.respondText(third) }
            await {
                chart.state.value == ChartState.Ready &&
                    chart.candles.value == parsedCandles(third, "15m")
            }

            line.text(trade(id = "200"))
            pass(10.seconds)
            val nextSocket = main.requests.receive()
            assertTrue(nextSocket.address.startsWith("/stream?"))
            val nextLine = nextSocket.accept()
            val burstStart = 1_000
            for (index in 1..1_000) {
                val price =
                    if (index == 1_000) "\"51030.36000000\"" else "\"51020.36000000\""
                nextLine.text(trade(price = price, id = "${burstStart + index}"))
            }
            await {
                livePrice.state.value is PriceState.Live &&
                    livePrice.takePrice() == LATER_PRICE
            }
            assertEquals(ChartState.Ready, chart.state.value)
            assertEquals(parsedCandles(third, "15m"), chart.candles.value)

            nextLine.text(candle(interval = "15m", changes = mapOf("h" to "\"40000.00\"")))
            val lastRest = main.requests.receive()
            val fourth = klinesText(300, 15, firstPrice = 5_300_000L)
            lastRest.answer.complete { call -> call.respondText(fourth) }
            await {
                chart.state.value == ChartState.Ready &&
                    chart.candles.value == parsedCandles(fourth, "15m")
            }
        }
}
