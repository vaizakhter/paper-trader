package io.github.vaizakhter.papertrader.chart

import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.price.BinanceSocket
import io.github.vaizakhter.papertrader.price.CandleUpdate
import io.github.vaizakhter.papertrader.price.LivePrice
import io.github.vaizakhter.papertrader.price.Network
import io.github.vaizakhter.papertrader.price.PriceMessage
import io.github.vaizakhter.papertrader.price.PriceState
import io.github.vaizakhter.papertrader.price.Socket
import io.github.vaizakhter.papertrader.price.SocketEvent
import io.github.vaizakhter.papertrader.price.readPriceMessage
import io.github.vaizakhter.papertrader.price.streamAddress
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.websocket.WebSockets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

// R-11: only run this test locally with REAL_BINANCE=true. CI never calls the real Binance.
class RealBinanceCandlesTest {
    private val main = "https://data-api.binance.vision/api/v3/klines"
    private val backup = "https://api.binance.com/api/v3/klines"

    @Test
    fun `T-14 REST candles read from both hosts and both intervals`() =
        runBlocking {
            assumeTrue(System.getenv("REAL_BINANCE") == "true")
            HttpClient(CIO).use { client ->
                val source = BinanceCandleSource(client)
                for (onBackup in listOf(false, true)) {
                    for (interval in listOf("15m", "1h")) {
                        val address = klinesAddress("BTCUSDT", interval, onBackup)
                        assertEquals(
                            "${if (onBackup) backup else main}?symbol=BTCUSDT&interval=$interval&limit=300",
                            address,
                        )
                        val reply = source.get(address)
                        check(reply is CandleReply.Ok) { "$address: $reply" }
                        val candles = checkNotNull(readKlines(reply.text, interval))
                        assertEquals(300, candles.size, address)
                        assertTrue(candles.all { it.interval == interval })
                        assertTrue(candles.zipWithNext().all { (a, b) -> a.start < b.start })
                        assertEquals(299, candles.count { it.finished }, address)
                        assertEquals(false, candles.last().finished)
                        assertTrue(
                            candles.all { it.open.cents > 0 && it.high.cents >= it.low.cents },
                        )
                    }
                }
            }
        }

    @Test
    fun `T-14 socket trades read from both hosts and changing interval keeps the price`() =
        runBlocking {
            assumeTrue(System.getenv("REAL_BINANCE") == "true")
            HttpClient(CIO) { install(WebSockets) }.use { client ->
                val socket = BinanceSocket(client)
                for (onBackup in listOf(false, true)) {
                    val price = firstGoodPrice(socket, onBackup)
                    assertTrue(price.cents > 0, "backup=$onBackup")
                }

                val sent = Collections.synchronizedList(mutableListOf<String>())
                val recording =
                    object : Socket {
                        override fun connect(
                            address: String,
                            send: Flow<String>,
                        ): Flow<SocketEvent> =
                            socket.connect(
                                address,
                                send.onEach { sent += it },
                            )
                    }
                val live =
                    LivePrice(
                        socket = recording,
                        network =
                            object : Network {
                                override val online = MutableStateFlow(true)
                            },
                        time = TimeSource.Monotonic,
                        dispatcher = Dispatchers.Default,
                        random = Random(1),
                        symbol = "btcusdt",
                    )
                live.enterForeground()
                withTimeout(20.seconds) {
                    live.state.first { it is PriceState.Live }
                }
                live.changeInterval("1h")
                withTimeout(15.seconds) {
                    while (
                        sent.none { it.contains("btcusdt@kline_1h") } ||
                        sent.none { it.contains("btcusdt@kline_15m") }
                    ) {
                        delay(20)
                    }
                }
                assertTrue(sent.any { it.contains("\"UNSUBSCRIBE\"") && it.contains("@kline_15m") })
                assertTrue(sent.any { it.contains("\"SUBSCRIBE\"") && it.contains("@kline_1h") })
                assertTrue(live.state.value is PriceState.Live)
                assertNotNull(live.takePrice())
                live.enterBackground()
            }
        }

    @Test
    fun `T-14 the chart loads from the real REST host and changes interval`() =
        runBlocking {
            assumeTrue(System.getenv("REAL_BINANCE") == "true")
            HttpClient(CIO) { install(WebSockets) }.use { client ->
                val socket = BinanceSocket(client)
                val live =
                    LivePrice(
                        socket = socket,
                        network =
                            object : Network {
                                override val online = MutableStateFlow(true)
                            },
                        time = TimeSource.Monotonic,
                        dispatcher = Dispatchers.Default,
                        random = Random(1),
                        symbol = "btcusdt",
                    )
                val store =
                    object : CandleStore {
                        private val saved = ConcurrentHashMap<String, SavedCandles>()

                        override suspend fun read(interval: String): SavedCandles? = saved[interval]

                        override suspend fun save(
                            interval: String,
                            candles: List<CandleUpdate>,
                            fetchedAt: kotlin.time.Instant,
                        ): Boolean {
                            saved[interval] = SavedCandles(fetchedAt, candles)
                            return true
                        }
                    }
                val chart =
                    ChartData(
                        source = BinanceCandleSource(client),
                        store = store,
                        price = live,
                        network =
                            object : Network {
                                override val online = MutableStateFlow(true)
                            },
                        dispatcher = Dispatchers.Default,
                        clock = Clock.System,
                        random = Random(1),
                        symbol = "btcusdt",
                    )
                live.enterForeground()
                chart.show()
                withTimeout(20.seconds) {
                    chart.state.first { it == ChartState.Ready }
                }
                assertEquals(300, chart.candles.value.size)
                assertTrue(chart.candles.value.all { it.interval == "15m" })
                withTimeout(20.seconds) {
                    live.state.first { it is PriceState.Live }
                }

                chart.changeInterval("1h")
                withTimeout(20.seconds) {
                    chart.state.first {
                        it == ChartState.Ready &&
                            chart.candles.value.any { c -> c.interval == "1h" }
                    }
                }
                assertEquals(300, chart.candles.value.size)
                assertTrue(chart.candles.value.all { it.interval == "1h" })

                chart.showsFrom(
                    chart.candles.value
                        .first()
                        .start,
                )
                withTimeout(20.seconds) { chart.candles.first { it.size >= 600 } }
                val starts = chart.candles.value.map { it.start }
                assertTrue(starts.zipWithNext().all { (a, b) -> b - a == 1.hours }, "$starts")
                assertTrue(live.state.value is PriceState.Live)
                chart.hide()
                live.enterBackground()
            }
        }

    private suspend fun firstGoodPrice(
        socket: BinanceSocket,
        onBackup: Boolean,
    ): Price =
        withTimeout(20.seconds) {
            socket
                .connect(
                    streamAddress("btcusdt", "15m", onBackup),
                    kotlinx.coroutines.flow.emptyFlow(),
                ).filterIsInstance<SocketEvent.Text>()
                .mapNotNull { event ->
                    val message = readPriceMessage(event.text, "btcusdt")
                    (message as? PriceMessage.GoodPrice)?.price
                }.first()
        }
}
