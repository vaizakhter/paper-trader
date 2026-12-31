package io.github.vaizakhter.papertrader.price

import io.github.vaizakhter.papertrader.fakes.FakeConnection
import io.github.vaizakhter.papertrader.fakes.FakeNetwork
import io.github.vaizakhter.papertrader.fakes.FakeSocket
import io.github.vaizakhter.papertrader.money.Price
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlin.random.Random
import kotlin.test.assertTrue
import kotlin.time.AbstractLongTimeSource
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.DurationUnit

// 2.8: the hosts and the stream, and L-17: no wait is longer than 30 s.
private const val STREAM = "/stream?streams=btcusdt@aggTrade/btcusdt@kline_15m"
internal const val MAIN = "wss://data-stream.binance.vision$STREAM"
internal const val BACKUP = "wss://stream.binance.com:9443$STREAM"
private val LONGEST_WAIT = 30.seconds

internal val PRICE = Price(5_107_505)

internal typealias Failure = suspend ConnectionSetup.(FakeConnection) -> Unit

// L-17 and L-21: each `Lost` and `Timeout`, and 403, 451 and 5xx replies. The last three are a
// broken `Socket`: a library can also throw a cancellation of its own, which is not the app's.
internal val failures: Map<String, Failure> =
    mapOf(
        "closed" to { it.deliver(SocketEvent.Closed) },
        "403" to { it.deliver(SocketEvent.Refused(403, null)) },
        "451" to { it.deliver(SocketEvent.Refused(451, null)) },
        "503" to { it.deliver(SocketEvent.Refused(503, null)) },
        "silent" to {
            it.deliver(SocketEvent.Open)
            pass(10.seconds)
        },
        "shutdown" to {
            it.deliver(SocketEvent.Open)
            it.deliver("""{"stream":"!serverShutdown","data":{"e":"serverShutdown","E":1}}""")
        },
        "rejected" to {
            it.deliver(SocketEvent.Open)
            it.deliver("""{"error":{"code":2,"msg":"Invalid request"},"id":1}""")
        },
        "ends" to { it.breakOff(null) },
        "throws" to { it.breakOff(IllegalStateException("Broken socket")) },
        "throws a cancellation" to { it.breakOff(CancellationException("Broken socket")) },
    )

internal class Opened(
    val connection: FakeConnection,
    val at: Duration,
)

@OptIn(ExperimentalCoroutinesApi::class)
internal class ConnectionSetup(
    val test: TestScope,
    private val seed: Int,
) {
    var timeReads = 0
        private set
    private var readsAtThisTime = 0
    private var lastRead = 0L
    val now: Duration get() = test.currentTime.milliseconds
    val network = FakeNetwork()
    val socket = FakeSocket()
    val livePrice = newStart()
    private val opened = ArrayDeque<Opened>()
    private var lastTradeId = 0L

    init {
        test.backgroundScope.launch {
            while (true) opened += Opened(socket.nextConnection(), now)
        }
    }

    fun newStart() =
        LivePrice(
            socket,
            network,
            object : AbstractLongTimeSource(DurationUnit.MILLISECONDS) {
                override fun read(): Long = readTime()
            },
            StandardTestDispatcher(test.testScheduler),
            Random(seed),
            "btcusdt",
        )

    // Time stands still in an endless loop without a wait, and the test would never end.
    private fun readTime(): Long {
        timeReads++
        readsAtThisTime = if (lastRead == test.currentTime) readsAtThisTime + 1 else 1
        lastRead = test.currentTime
        check(readsAtThisTime < 10_000) { "The app loops without a wait" }
        return lastRead
    }

    fun pass(time: Duration) {
        test.advanceTimeBy(time)
        test.runCurrent()
    }

    fun openedNow(): Opened? {
        test.runCurrent()
        return opened.removeFirstOrNull()
    }

    fun nextOpened(within: Duration = LONGEST_WAIT): Opened {
        val end = now + within
        while (true) {
            openedNow()?.let { return it }
            assertTrue(now <= end, "No connection within $within")
            test.advanceTimeBy(10.milliseconds)
        }
    }

    suspend fun fail(times: Int) =
        repeat(times) { nextOpened().connection.deliver(SocketEvent.Closed) }

    suspend fun FakeConnection.deliverTrade() =
        assertTrue(deliver(trade(PRICE.cents, ++lastTradeId)), "Closed too early")

    suspend fun FakeConnection.stayLive(time: Duration) {
        deliver(SocketEvent.Open)
        val end = now + time
        while (now < end) {
            deliverTrade()
            pass(minOf(5.seconds, end - now))
        }
    }

    fun FakeConnection.breakOff(error: Throwable?) {
        endWithoutClosed(error)
        test.runCurrent()
    }

    fun loseNetwork() {
        network.online.value = false
        test.runCurrent()
    }

    fun returnNetwork() {
        network.online.value = true
        test.runCurrent()
    }
}

// `runTest` never ends while the app keeps retrying, as it must (L-17).
@OptIn(ExperimentalCoroutinesApi::class)
internal fun <T> connectionTest(
    seed: Int = 1,
    body: suspend ConnectionSetup.() -> T,
): T {
    val test = TestScope()
    val result = test.async { ConnectionSetup(test, seed).body() }
    do {
        val before = test.currentTime
        test.runCurrent()
    } while (result.isActive && test.currentTime > before)
    assertTrue(result.isCompleted, "The test waits for something that never comes")
    return result.getCompleted()
}
