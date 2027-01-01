package io.github.vaizakhter.papertrader.price

import io.github.vaizakhter.papertrader.money.Price
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.withContext
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.AbstractLongTimeSource
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.DurationUnit

// 2.8: the two hosts.
private const val MAIN_HOST = "wss://data-stream.binance.vision/"
private const val BACKUP_HOST = "wss://stream.binance.com:9443/"

// "51020.36000000" in the sample message.
private val PRICE = Price(5_102_036)
private val ONE_MS = 1.milliseconds

// L-17: the longest waits after the first three failures.
private val FIRST_WAITS = listOf(1.seconds, 2.seconds, 4.seconds)

// L-17: and the two after them. The next one is 30 s.
private val WAITS_BEFORE_THE_LONGEST = FIRST_WAITS + listOf(8.seconds, 16.seconds)

private object ShortestWait : Random() {
    override fun nextBits(bitCount: Int): Int = 0
}

private object LongestWait : Random() {
    override fun nextBits(bitCount: Int): Int = 0

    override fun nextLong(until: Long): Long = until - 1
}

private class OrderConnection(
    val address: String,
    val openedAt: Duration,
) {
    val events = Channel<SocketEvent>(Channel.UNLIMITED)
    val sent = mutableListOf<String>()
}

@OptIn(ExperimentalCoroutinesApi::class)
private class OrderSetup(
    random: Random = ShortestWait,
) : Socket {
    private val test = TestScope()
    private val online = MutableStateFlow(true)
    private val connections = mutableListOf<OrderConnection>()
    private var readsAtThisTime = 0
    private var lastRead = 0L
    private var loops = false
    private var lastTradeId = 0

    val now: Duration get() = test.currentTime.milliseconds
    val connection: OrderConnection get() = connections.last()
    val openedAt: List<Duration> get() = connections.map { it.openedAt }
    val addresses: List<String> get() = connections.map { it.address.substringBefore("stream?") }
    val shownEnds = mutableListOf<Duration>()
    var closing = CompletableDeferred(Unit)

    val livePrice =
        LivePrice(
            socket = this,
            network =
                object : Network {
                    override val online = this@OrderSetup.online
                },
            time =
                object : AbstractLongTimeSource(DurationUnit.MILLISECONDS) {
                    override fun read(): Long = readTime()
                },
            dispatcher = StandardTestDispatcher(test.testScheduler),
            random = random,
            symbol = SYMBOL,
        )

    init {
        test.backgroundScope.launch {
            livePrice.shown.collect { shown ->
                (shown.status as? PriceStatus.Busy)?.let { shownEnds += now + it.left }
            }
        }
    }

    // Time stands still in a loop that never suspends, and the test would never end.
    private fun readTime(): Long {
        readsAtThisTime = if (lastRead == test.currentTime) readsAtThisTime + 1 else 1
        lastRead = test.currentTime
        loops = loops || readsAtThisTime > 10_000
        check(!loops) { "The app loops without a wait" }
        return lastRead
    }

    override fun connect(
        address: String,
        send: Flow<String>,
    ): Flow<SocketEvent> =
        flow {
            val opened = OrderConnection(address, now)
            connections += opened
            try {
                coroutineScope {
                    for (event in opened.events) {
                        emit(event)
                        if (event == SocketEvent.Closed) break
                        if (event == SocketEvent.Open) {
                            launch { send.collect { opened.sent += it } }
                        }
                    }
                    currentCoroutineContext().cancelChildren()
                }
            } finally {
                withContext(NonCancellable) { closing.await() }
            }
        }

    fun run() {
        test.runCurrent()
        assertFalse(loops, "The app loops without a wait")
    }

    fun passTo(time: Duration) {
        test.advanceTimeBy(time - now)
        run()
    }

    fun pass(time: Duration) = passTo(now + time)

    fun deliver(event: SocketEvent) {
        assertTrue(connection.events.trySend(event).isSuccess)
        run()
    }

    fun deliverTrade() = deliver(SocketEvent.Text(trade(id = "${++lastTradeId}")))

    fun enterForeground() {
        livePrice.enterForeground()
        run()
    }

    fun enterBackground() {
        livePrice.enterBackground()
        run()
    }

    fun restAsksToWait(asked: Duration) {
        livePrice.restAskedToWait(asked)
        run()
    }

    fun changeInterval(interval: String) {
        livePrice.changeInterval(interval)
        run()
    }

    fun setOnline(isOnline: Boolean) {
        online.value = isOnline
        run()
    }

    fun goLive() {
        enterForeground()
        deliver(SocketEvent.Open)
        deliverTrade()
        assertEquals(PRICE, atOnce { livePrice.takePrice() })
    }

    // The next drop waits 30 s, and nothing else can change that before 30 s of Live (L-18).
    fun failUntilTheLongestWait() {
        enterForeground()
        for (wait in WAITS_BEFORE_THE_LONGEST) {
            deliver(SocketEvent.Closed)
            pass(wait)
        }
    }

    fun <T> atOnce(ask: suspend () -> T): T {
        val answer = test.async { ask() }
        run()
        assertTrue(answer.isCompleted, "No answer at once")
        return answer.getCompleted()
    }
}

class LivePriceWaitOrderTest {
    // L-20: nothing is sent until the wait is over. L-21: a 429 is not a failure, so the host
    // still switches at the third real one. L-17: and the random waits are still the next ones.
    private fun waitWhileOldCloses(
        failures: Int,
        end: OrderSetup.() -> Unit,
    ) = with(OrderSetup(LongestWait)) {
        goLive()
        pass(1.seconds)
        closing = CompletableDeferred()
        end()
        pass(1.seconds)
        restAsksToWait(30.seconds)
        val opened = mutableListOf(Duration.ZERO, now + 30.seconds)

        pass(1.seconds)
        closing.complete(Unit)
        passTo(opened.last() - ONE_MS)
        assertEquals(opened.take(1), openedAt, "Opened before the wait is over")
        assertNull(atOnce { livePrice.takePrice() })
        pass(ONE_MS)
        assertEquals(opened, openedAt)
        assertEquals(LiveHost(onBackup = false, switches = 0), livePrice.host.value)

        for (wait in FIRST_WAITS.drop(failures)) {
            opened += now + wait
            deliver(SocketEvent.Closed)
            pass(wait)
        }
        assertEquals(opened, openedAt)
        assertEquals(List(opened.size - 1) { MAIN_HOST } + BACKUP_HOST, addresses)
        assertEquals(LiveHost(onBackup = true, switches = 1), livePrice.host.value)
    }

    @Test
    fun `L-20 a try after a drop that waits for the old connection waits for REST too`() =
        waitWhileOldCloses(failures = 1) { deliver(SocketEvent.Closed) }

    @Test
    fun `L-20 a try after a return that waits for the old connection waits for REST too`() =
        waitWhileOldCloses(failures = 0) {
            enterBackground()
            enterForeground()
        }

    // 2.3: "Retrying at 14:35" is the time at which the app really tries again. The socket asks
    // at 1 s for 10 s, and REST asks at 6 s.
    private fun shownEndAfter(
        rest: Duration,
        ends: List<Duration>,
    ) = with(OrderSetup()) {
        enterForeground()
        pass(1.seconds)
        deliver(SocketEvent.Refused(429, 10.seconds))
        passTo(6.seconds)
        assertEquals(listOf(11.seconds), shownEnds)

        restAsksToWait(rest)

        pass(1.seconds)
        assertEquals(ends, shownEnds, "REST asked for $rest")
        passTo(ends.last())
        assertEquals(listOf(Duration.ZERO, ends.last()), openedAt, "REST asked for $rest")
    }

    @Test
    fun `2_3 a longer REST wait moves the shown end of a socket wait`() {
        for (rest in listOf(5.seconds + ONE_MS, 20.seconds)) {
            shownEndAfter(rest, ends = listOf(11.seconds, 6.seconds + rest))
        }
    }

    @Test
    fun `2_3 a REST wait that is not longer leaves the shown end of a socket wait`() {
        for (rest in listOf(1.seconds, 5.seconds - ONE_MS, 5.seconds)) {
            shownEndAfter(rest, ends = listOf(11.seconds))
        }
    }

    // 2.8: the messages that change the interval, each with the next id.
    private fun messages(
        old: String,
        new: String,
        firstId: Int,
    ) = listOf(
        """{"method":"UNSUBSCRIBE","params":["btcusdt@kline_$old"],"id":$firstId}""",
        """{"method":"SUBSCRIBE","params":["btcusdt@kline_$new"],"id":${firstId + 1}}""",
    )

    private fun changesDuringWait(
        changes: List<String>,
        sent: List<String>,
        later: List<String>,
    ) = with(OrderSetup()) {
        goLive()
        restAsksToWait(5.seconds)

        for (interval in changes) {
            changeInterval(interval)
            pass(1.seconds)
        }

        passTo(5.seconds - ONE_MS)
        assertEquals(emptyList(), connection.sent)
        pass(ONE_MS)
        assertEquals(sent, connection.sent)
        pass(2.seconds)
        assertEquals(sent, connection.sent)

        changeInterval("1w")
        pass(1.seconds)
        assertEquals(sent + later, connection.sent)
        assertEquals(PRICE, atOnce { livePrice.takePrice() })
        assertEquals(listOf(Duration.ZERO), openedAt)
    }

    @Test
    fun `C-5 and L-20 three changes during a wait send only the last one after it`() =
        changesDuringWait(
            changes = listOf("1h", "4h", "1d"),
            sent = messages("15m", "1d", firstId = 1),
            later = messages("1d", "1w", firstId = 3),
        )

    @Test
    fun `C-5 and L-20 a change and back during a wait sends nothing`() =
        changesDuringWait(
            changes = listOf("1h", "15m"),
            sent = emptyList(),
            later = messages("15m", "1w", firstId = 1),
        )

    @Test
    fun `L-20 a drop during a REST wait is followed by one try when the wait ends`() =
        with(OrderSetup()) {
            goLive()
            restAsksToWait(30.seconds)
            pass(5.seconds)
            deliverTrade()
            assertEquals(PRICE, atOnce { livePrice.takePrice() })
            pass(5.seconds)
            assertEquals(PRICE, atOnce { livePrice.takePrice() })

            deliver(SocketEvent.Closed)

            while (now < 29.seconds) {
                assertNull(atOnce { livePrice.takePrice() })
                pass(1.seconds)
            }
            passTo(30.seconds - ONE_MS)
            assertNull(atOnce { livePrice.takePrice() })
            assertEquals(listOf(Duration.ZERO), openedAt)
            pass(ONE_MS)
            assertNull(atOnce { livePrice.takePrice() })
            pass(5.seconds)
            assertEquals(listOf(Duration.ZERO, 30.seconds), openedAt)
        }

    // L-16: at once on return, but L-20 comes first.
    @Test
    fun `L-20 and L-16 a return from the background connects when the REST wait is over`() {
        val returns =
            listOf(
                10.seconds to 30.seconds,
                20.seconds to 30.seconds,
                30.seconds - ONE_MS to 30.seconds,
                30.seconds to 30.seconds,
                45.seconds to 45.seconds,
            )
        for ((returnAt, connectAt) in returns) {
            with(OrderSetup()) {
                goLive()
                restAsksToWait(30.seconds)
                passTo(5.seconds)
                enterBackground()
                passTo(returnAt)
                assertEquals(listOf(Duration.ZERO), openedAt)

                enterForeground()

                assertNull(atOnce { livePrice.takePrice() })
                passTo(connectAt + 5.seconds)
                assertEquals(listOf(Duration.ZERO, connectAt), openedAt, "Return at $returnAt")
            }
        }
    }

    // The first wait is asked at 0 s and the second at 5 s. The later end counts, which is not
    // always the one of the longer wait.
    @Test
    fun `L-20 the later end counts for a REST wait and a socket wait in any order`() {
        val waits =
            listOf(
                Triple(60.seconds, 20.seconds, 60.seconds),
                Triple(20.seconds, 60.seconds, 65.seconds),
                Triple(20.seconds, 15.seconds - ONE_MS, 20.seconds),
                Triple(20.seconds, 15.seconds + ONE_MS, 20.seconds + ONE_MS),
            )
        for ((first, second, end) in waits) {
            for (isRestFirst in listOf(true, false)) {
                with(OrderSetup()) {
                    val socketAsks = { asked: Duration -> deliver(SocketEvent.Refused(429, asked)) }
                    enterForeground()
                    if (isRestFirst) restAsksToWait(first) else socketAsks(first)
                    pass(5.seconds)

                    if (isRestFirst) socketAsks(second) else restAsksToWait(second)

                    val case = "$first, then $second, REST first: $isRestFirst"
                    assertEquals(end - now, atOnce { livePrice.waitLeft() }, case)
                    passTo(end + 1.seconds)
                    assertEquals(listOf(Duration.ZERO, end), openedAt, case)
                }
            }
        }
    }

    // L-17: the first failure waits 1 s at most, here exactly 1 s.
    @Test
    fun `L-20 a drop after an ended REST wait retries after its normal wait`() {
        for (dropAt in listOf(5.seconds - ONE_MS, 5.seconds, 8.seconds)) {
            with(OrderSetup(LongestWait)) {
                goLive()
                restAsksToWait(5.seconds)
                passTo(dropAt)
                val left = (5.seconds - dropAt).coerceAtLeast(Duration.ZERO)
                assertEquals(left, atOnce { livePrice.waitLeft() })

                deliver(SocketEvent.Closed)

                assertEquals(left, atOnce { livePrice.waitLeft() }, "Drop: $dropAt")
                pass(2.seconds)
                assertEquals(listOf(Duration.ZERO, dropAt + 1.seconds), openedAt, "Drop: $dropAt")
                assertEquals(Duration.ZERO, atOnce { livePrice.waitLeft() })
            }
        }
    }

    @Test
    fun `L-19 a network that returns after an ended REST wait retries at once`() {
        val returns =
            listOf(
                Triple(4.5.seconds, 5.seconds - ONE_MS, false),
                Triple(4.5.seconds, 5.seconds, true),
                Triple(4.5.seconds, 5.2.seconds, true),
                Triple(5.seconds, 5.2.seconds, true),
            )
        for ((dropAt, returnAt, isAtOnce) in returns) {
            with(OrderSetup(LongestWait)) {
                goLive()
                restAsksToWait(5.seconds)
                passTo(dropAt)
                deliver(SocketEvent.Closed)
                setOnline(false)
                passTo(returnAt)

                setOnline(true)

                val opened = listOf(Duration.ZERO) + if (isAtOnce) listOf(returnAt) else emptyList()
                assertEquals(opened, openedAt, "Drop at $dropAt, return at $returnAt")
            }
        }
    }

    private fun loseNetwork(setup: OrderSetup) = setup.setOnline(false)

    private fun returnNetwork(setup: OrderSetup) = setup.setOnline(true)

    private fun leaveApp(setup: OrderSetup) = setup.enterBackground()

    private fun returnToApp(setup: OrderSetup) = setup.enterForeground()

    // All times count from the moment of the REST wait. The drop was 1 s before it, so the
    // random wait ends at 29 s.
    private fun triesAfterReturn(
        rest: Duration?,
        returnAt: Duration,
        tryAt: Duration,
        leave: (OrderSetup) -> Unit,
        comeBack: (OrderSetup) -> Unit,
    ) = with(OrderSetup(LongestWait)) {
        failUntilTheLongestWait()
        deliver(SocketEvent.Closed)
        pass(1.seconds)
        val start = now
        val before = openedAt
        if (rest != null) restAsksToWait(rest)
        pass(1.seconds)
        leave(this)
        passTo(start + returnAt)
        assertEquals(before, openedAt)

        comeBack(this)

        assertNull(atOnce { livePrice.takePrice() })
        passTo(start + tryAt + 5.seconds)
        val tries = openedAt.drop(before.size).map { it - start }
        assertEquals(listOf(tryAt), tries, "REST asked for $rest, return at $returnAt")
    }

    // L-19: the network's return retries at once, but L-20 comes first.
    @Test
    fun `L-19 and L-20 a network that returns during a REST wait tries when the wait ends`() {
        for (returnAt in listOf(2.seconds, 5.seconds - ONE_MS)) {
            triesAfterReturn(5.seconds, returnAt, 5.seconds, ::loseNetwork, ::returnNetwork)
        }
    }

    @Test
    fun `L-19 a network that returns with no REST wait left ends a long random wait`() {
        triesAfterReturn(null, 2.seconds, 2.seconds, ::loseNetwork, ::returnNetwork)
        for (returnAt in listOf(5.seconds, 6.seconds)) {
            triesAfterReturn(5.seconds, returnAt, returnAt, ::loseNetwork, ::returnNetwork)
        }
    }

    // L-16: a return connects at once, but L-20 comes first.
    @Test
    fun `L-16 and L-20 a return to the app during a REST wait tries when the wait ends`() {
        for (returnAt in listOf(2.seconds, 5.seconds - ONE_MS)) {
            triesAfterReturn(5.seconds, returnAt, 5.seconds, ::leaveApp, ::returnToApp)
        }
    }

    @Test
    fun `L-16 a return to the app with no REST wait left ends a long random wait`() {
        triesAfterReturn(null, 2.seconds, 2.seconds, ::leaveApp, ::returnToApp)
        for (returnAt in listOf(5.seconds, 6.seconds)) {
            triesAfterReturn(5.seconds, returnAt, returnAt, ::leaveApp, ::returnToApp)
        }
    }

    @Test
    fun `L-20 a REST wait that ends after the random wait holds after any return`() {
        for (returnAt in listOf(2.seconds, 35.seconds)) {
            triesAfterReturn(40.seconds, returnAt, 40.seconds, ::leaveApp, ::returnToApp)
            triesAfterReturn(40.seconds, returnAt, 40.seconds, ::loseNetwork, ::returnNetwork)
        }
    }

    // 2.3: "Retrying at 14:35" names the real next try, and L-17 waits 30 s here.
    @Test
    fun `2_3 a drop during a REST wait shows the later random try`() =
        with(OrderSetup(LongestWait)) {
            failUntilTheLongestWait()
            deliver(SocketEvent.Open)
            deliverTrade()
            restAsksToWait(5.seconds)
            pass(1.seconds)
            val tryAt = now + 30.seconds

            deliver(SocketEvent.Closed)

            pass(1.seconds)
            assertEquals(listOf(tryAt), shownEnds)
            passTo(tryAt - ONE_MS)
            assertTrue(openedAt.last() < tryAt - 30.seconds, "$openedAt")
            pass(ONE_MS)
            assertEquals(tryAt, openedAt.last())
            assertEquals(listOf(tryAt), shownEnds)
        }

    private fun shownForRestAfterDrop(
        rest: Duration,
        end: Duration,
    ) = with(OrderSetup(LongestWait)) {
        failUntilTheLongestWait()
        deliver(SocketEvent.Closed)
        pass(1.seconds)
        val start = now

        restAsksToWait(rest)

        passTo(start + end)
        assertEquals(listOf(end), shownEnds.map { it - start }, "REST asked for $rest")
        assertEquals(end, openedAt.last() - start, "REST asked for $rest")
    }

    @Test
    fun `2_3 a REST wait that ends before the random wait shows the random try`() {
        for (rest in listOf(5.seconds, 29.seconds - ONE_MS)) {
            shownForRestAfterDrop(rest, end = 29.seconds)
        }
    }

    @Test
    fun `2_3 a REST wait that does not end before the random wait shows its own end`() {
        for (rest in listOf(29.seconds, 29.seconds + ONE_MS, 40.seconds)) {
            shownForRestAfterDrop(rest, end = rest)
        }
    }

    private fun shownAfterReturn(
        leave: (OrderSetup) -> Unit,
        comeBack: (OrderSetup) -> Unit,
    ) = with(OrderSetup(LongestWait)) {
        failUntilTheLongestWait()
        deliver(SocketEvent.Closed)
        pass(1.seconds)
        val start = now
        restAsksToWait(5.seconds)
        pass(1.seconds)
        leave(this)
        pass(1.seconds)

        comeBack(this)

        passTo(start + 5.seconds)
        assertEquals(listOf(29.seconds, 5.seconds), shownEnds.map { it - start })
        assertEquals(5.seconds, openedAt.last() - start)
    }

    @Test
    fun `2_3 a returning network moves the shown try to the end of the REST wait`() =
        shownAfterReturn(::loseNetwork, ::returnNetwork)

    @Test
    fun `2_3 a return to the app moves the shown try to the end of the REST wait`() =
        shownAfterReturn(::leaveApp, ::returnToApp)

    @Test
    fun `C-5 and L-20 a held interval message waits for the later of two REST waits`() {
        for ((second, end) in listOf(6.seconds to 9.seconds, 1.seconds to 5.seconds)) {
            with(OrderSetup()) {
                goLive()
                restAsksToWait(5.seconds)
                changeInterval("1h")
                pass(3.seconds)

                restAsksToWait(second)

                passTo(end - ONE_MS)
                assertEquals(emptyList(), connection.sent, "REST then asked for $second")
                pass(ONE_MS)
                val sent = messages("15m", "1h", firstId = 1)
                assertEquals(sent, connection.sent, "REST then asked for $second")
                assertEquals(PRICE, atOnce { livePrice.takePrice() })
            }
        }
    }
}
