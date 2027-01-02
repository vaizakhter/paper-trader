package io.github.vaizakhter.papertrader.chart

import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.price.CandleUpdate
import io.github.vaizakhter.papertrader.price.LivePrice
import io.github.vaizakhter.papertrader.price.Network
import io.github.vaizakhter.papertrader.price.Socket
import io.github.vaizakhter.papertrader.price.SocketEvent
import io.github.vaizakhter.papertrader.price.candle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlin.random.Random
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant

internal val CHART_START = 1_798_711_200_000L

internal fun money(cents: Long): String =
    "${cents / 100}.${(cents % 100).toString().padStart(2, '0')}"

internal fun klinesText(
    count: Int,
    intervalMinutes: Int = 15,
    start: Long = CHART_START,
    firstPrice: Long = 5_000_000L,
): String {
    val step = intervalMinutes * 60_000L
    return (0 until count).joinToString(prefix = "[", postfix = "]") { index ->
        val at = start + index * step
        val price = firstPrice + index
        val open = money(price)
        val high = money(price + 100)
        val low = money(price - 100)
        val close = money(price)
        """[$at,"$open","$high","$low","$close","1.00000000",${at + step - 1},"1.00000000",${index + 1},"0","0","0"]"""
    }
}

internal fun badKlinesText(): String =
    klinesText(1).replace("\"${money(5_000_100L)}\"", "\"${money(4_990_000L)}\"")

internal fun parsedCandles(
    text: String,
    interval: String,
): List<CandleUpdate> = checkNotNull(readKlines(text, interval))

internal class TestNetwork : Network {
    override val online = MutableStateFlow(true)
}

internal class TestClock(
    var time: Instant = Instant.parse("2026-12-31T14:32:08Z"),
) : Clock {
    override fun now(): Instant = time
}

internal class TestStore : CandleStore {
    val saved = mutableMapOf<String, SavedCandles>()
    val savedTimes = mutableListOf<Pair<String, Instant>>()
    val saves = mutableListOf<Triple<String, List<CandleUpdate>, Instant>>()
    var readThrows = false
    var heldRead: CompletableDeferred<Unit>? = null
    var heldSave: CompletableDeferred<Unit>? = null
    var saveThrows = false
    var saveResult = true

    override suspend fun read(interval: String): SavedCandles? {
        if (readThrows) throw IllegalStateException("The saved candles are broken")
        heldRead?.await()
        return saved[interval]
    }

    override suspend fun save(
        interval: String,
        candles: List<CandleUpdate>,
        fetchedAt: Instant,
    ): Boolean {
        heldSave?.await()
        if (saveThrows) throw IllegalStateException("The disk is full")
        saves += Triple(interval, candles, fetchedAt)
        if (!saveResult) return false
        savedTimes += interval to fetchedAt
        saved[interval] = SavedCandles(fetchedAt, candles)
        return true
    }
}

internal fun messageText(update: CandleUpdate): String =
    candle(
        interval = update.interval,
        changes =
            mapOf(
                "t" to "${update.start.toEpochMilliseconds()}",
                "o" to priceText(update.open),
                "h" to priceText(update.high),
                "l" to priceText(update.low),
                "c" to priceText(update.close),
                "v" to numberText(update.volume.value, decimals = 8),
                "n" to "${update.trades}",
                "x" to "${update.finished}",
            ),
    )

private fun priceText(price: Price) = numberText(price.cents, decimals = 2)

private fun numberText(
    units: Long,
    decimals: Int,
): String {
    val digits = "$units".padStart(decimals + 1, '0')
    return "\"${digits.dropLast(decimals)}.${digits.takeLast(decimals)}\""
}

private class TestSocket : Socket {
    val addresses = mutableListOf<String>()
    var line = Channel<SocketEvent>(Channel.UNLIMITED)

    override fun connect(
        address: String,
        send: Flow<String>,
    ): Flow<SocketEvent> =
        flow {
            addresses += address
            line = Channel(Channel.UNLIMITED)
            for (event in line) emit(event)
        }
}

private object ShortestWait : Random() {
    override fun nextBits(bitCount: Int): Int = 0
}

@OptIn(ExperimentalCoroutinesApi::class)
internal class TestPrice(
    private val test: TestScope,
    network: Network,
) {
    private val socket = TestSocket()
    val live =
        LivePrice(
            socket = socket,
            network = network,
            time = test.testScheduler.timeSource,
            dispatcher = StandardTestDispatcher(test.testScheduler),
            random = ShortestWait,
            symbol = "btcusdt",
        )
    val addresses: List<String> get() = socket.addresses

    fun connect() {
        live.enterForeground()
        test.runCurrent()
        deliver(SocketEvent.Open)
    }

    fun disconnect() {
        live.enterBackground()
        test.runCurrent()
    }

    // 2.8: a candle without its fields is broken, and a broken candle reloads the chart.
    fun sendReload() {
        deliver(SocketEvent.Text("""{"stream":"btcusdt@kline_15m","data":{}}"""))
    }

    fun send(update: CandleUpdate) {
        deliver(SocketEvent.Text(messageText(update)))
    }

    fun trade(
        id: Int,
        cents: Long,
    ) {
        deliver(
            SocketEvent.Text(
                """{"stream":"btcusdt@aggTrade","data":{"e":"aggTrade","s":"BTCUSDT","a":$id,""" +
                    """"p":"${money(cents)}"}}""",
            ),
        )
    }

    // L-21: three failures in a row.
    fun switchHost() {
        connect()
        repeat(3) { deliver(SocketEvent.Closed) }
        deliver(SocketEvent.Open)
    }

    private fun deliver(event: SocketEvent) {
        check(socket.line.trySend(event).isSuccess) { "The socket is closed" }
        test.runCurrent()
    }
}

internal class TestSource : CandleSource {
    val addresses = mutableListOf<String>()
    val cancelled = mutableListOf<Int>()
    private val held = mutableMapOf<Int, CompletableDeferred<CandleReply>>()
    private var calls = 0
    var onGet: suspend (String, Int) -> CandleReply = { _, _ -> CandleReply.Failed }

    override suspend fun get(address: String): CandleReply {
        val number = ++calls
        addresses += address
        return try {
            held.remove(number)?.await() ?: onGet(address, number)
        } catch (cancelled: CancellationException) {
            this.cancelled += number
            throw cancelled
        }
    }

    fun hold(number: Int): CompletableDeferred<CandleReply> =
        CompletableDeferred<CandleReply>().also { held[number] = it }
}

internal object MaxRandom : Random() {
    override fun nextBits(bitCount: Int): Int = if (bitCount <= 0) 0 else (1 shl bitCount) - 1

    override fun nextLong(until: Long): Long = until - 1
}

@OptIn(ExperimentalCoroutinesApi::class)
internal class ChartSetup(
    val test: TestScope,
    random: Random = Random(1),
) {
    val network = TestNetwork()
    val price = TestPrice(test, network)
    val store = TestStore()
    val source = TestSource()
    val clock = TestClock()
    val chart =
        ChartData(
            source = source,
            store = store,
            price = price.live,
            network = network,
            dispatcher = StandardTestDispatcher(test.testScheduler),
            clock = clock,
            random = random,
            symbol = "btcusdt",
        )

    fun pass(time: Duration) {
        test.testScheduler.advanceTimeBy(time)
        test.runCurrent()
    }

    fun runCurrent() {
        test.runCurrent()
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
internal fun <T> chartTest(
    random: Random = Random(1),
    body: suspend ChartSetup.() -> T,
): T {
    val test = TestScope()
    val result = test.async { ChartSetup(test, random).body() }
    do {
        val before = test.testScheduler.currentTime
        test.runCurrent()
    } while (result.isActive && test.testScheduler.currentTime > before)
    assertTrue(result.isCompleted, "The test waits for something that never comes")
    return result.getCompleted()
}
