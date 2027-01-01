package io.github.vaizakhter.papertrader.chart

import io.github.vaizakhter.papertrader.price.CandleEvent
import io.github.vaizakhter.papertrader.price.CandleUpdate
import io.github.vaizakhter.papertrader.price.LiveHost
import io.github.vaizakhter.papertrader.price.Network
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlin.random.Random
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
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
    var saveThrows = false
    var saveResult = true

    override suspend fun read(interval: String): SavedCandles? {
        if (readThrows) throw IllegalStateException("The saved candles are broken")
        return saved[interval]
    }

    override suspend fun save(
        interval: String,
        candles: List<CandleUpdate>,
        fetchedAt: Instant,
    ): Boolean {
        if (saveThrows) throw IllegalStateException("The disk is full")
        saves += Triple(interval, candles, fetchedAt)
        if (!saveResult) return false
        savedTimes += interval to fetchedAt
        saved[interval] = SavedCandles(fetchedAt, candles)
        return true
    }
}

internal class TestPriceLink(
    private val now: () -> Duration,
) : PriceLink {
    private val hostState = MutableStateFlow(LiveHost(onBackup = false, switches = 0))
    override val host: StateFlow<LiveHost> = hostState
    private val candleEvents = MutableSharedFlow<CandleEvent>(extraBufferCapacity = 16)
    override val candles: Flow<CandleEvent> = candleEvents
    val changedIntervals = mutableListOf<String>()
    val waitsAsked = mutableListOf<Duration>()
    private var waitUntil = Duration.ZERO

    override suspend fun waitLeft(): Duration {
        val left = waitUntil - now()
        return if (left.isPositive()) left else Duration.ZERO
    }

    override fun restAskedToWait(asked: Duration) {
        waitsAsked += asked
        val until = now() + asked
        if (until > waitUntil) waitUntil = until
    }

    override fun changeInterval(interval: String) {
        changedIntervals += interval
    }

    fun switchHost(onBackup: Boolean) {
        val current = hostState.value
        hostState.value = LiveHost(onBackup = onBackup, switches = current.switches + 1)
    }

    fun sendReload() {
        check(candleEvents.tryEmit(CandleEvent.Reload)) { "The reload was not buffered" }
    }
}

internal class TestSource : CandleSource {
    val addresses = mutableListOf<String>()
    val cancelled = mutableListOf<Int>()
    private val held = mutableMapOf<Int, CompletableDeferred<CandleReply>>()
    private var calls = 0
    var onGet: suspend (String, Int) -> CandleReply = { _, number ->
        held.remove(number)?.await() ?: CandleReply.Failed
    }

    override suspend fun get(address: String): CandleReply {
        val number = ++calls
        addresses += address
        return try {
            onGet(address, number)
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
    val price = TestPriceLink { test.testScheduler.currentTime.milliseconds }
    val store = TestStore()
    val source = TestSource()
    val clock = TestClock()
    val chart =
        ChartData(
            source = source,
            store = store,
            price = price,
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
