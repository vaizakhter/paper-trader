package io.github.vaizakhter.papertrader.price

import io.github.vaizakhter.papertrader.money.Price
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

// 2.8: the two hosts and the combined stream. The chart starts on 15m.
private const val MAIN =
    "wss://data-stream.binance.vision/stream" +
        "?streams=btcusdt@aggTrade/btcusdt@kline_15m"
private const val BACKUP =
    "wss://stream.binance.com:9443/stream" +
        "?streams=btcusdt@aggTrade/btcusdt@kline_15m"

// "51020.36000000" in the sample message.
private val PRICE = Price(5_102_036)

// L-17: the shortest random wait is none.
private val NO_WAIT =
    object : Random() {
        override fun nextBits(bitCount: Int): Int = 0
    }

// L-17: the longest random wait at each step.
private val LONGEST_WAIT =
    object : Random() {
        override fun nextBits(bitCount: Int): Int = 0

        override fun nextLong(until: Long): Long = until - 1
    }

private class TestConnection(
    val address: String,
) {
    class Delivery(
        val event: SocketEvent,
    ) {
        val taken = CompletableDeferred<Boolean>()
    }

    val deliveries =
        Channel<Delivery>(Channel.UNLIMITED) { it.taken.complete(false) }

    val sent = mutableListOf<String>()

    suspend fun deliver(event: SocketEvent): Boolean {
        val delivery = Delivery(event)
        return deliveries.trySend(delivery).isSuccess && delivery.taken.await()
    }

    suspend fun deliver(text: String): Boolean = deliver(SocketEvent.Text(text))
}

private class TestSocket : Socket {
    private val connections = Channel<TestConnection>(Channel.UNLIMITED)
    val addresses = mutableListOf<String>()

    override fun connect(
        address: String,
        send: Flow<String>,
    ): Flow<SocketEvent> =
        flow {
            val connection = TestConnection(address)
            addresses += address
            connections.send(connection)
            try {
                coroutineScope {
                    for (delivery in connection.deliveries) {
                        try {
                            emit(delivery.event)
                            delivery.taken.complete(true)
                        } finally {
                            delivery.taken.complete(false)
                        }
                        if (delivery.event == SocketEvent.Closed) break
                        if (delivery.event == SocketEvent.Open) {
                            launch { send.collect { connection.sent += it } }
                        }
                    }
                    currentCoroutineContext().cancelChildren()
                }
            } finally {
                connection.deliveries.cancel()
            }
        }

    fun nextConnection(): TestConnection =
        connections.tryReceive().getOrNull()
            ?: error("No connection was opened. Addresses: $addresses")
}

@OptIn(ExperimentalCoroutinesApi::class)
private class Setup(
    val test: TestScope,
    private val random: Random = NO_WAIT,
) {
    val socket = TestSocket()
    val online = MutableStateFlow(true)
    val network =
        object : Network {
            override val online = this@Setup.online
        }
    val livePrice = newLivePrice()

    fun newLivePrice(): LivePrice =
        LivePrice(
            socket = socket,
            network = network,
            time = test.testScheduler.timeSource,
            dispatcher = StandardTestDispatcher(test.testScheduler),
            random = random,
            symbol = SYMBOL,
        )

    fun run() {
        test.runCurrent()
    }

    fun pass(duration: Duration) {
        test.advanceTimeBy(duration)
        test.runCurrent()
    }

    fun nextConnection(): TestConnection {
        test.runCurrent()
        return socket.nextConnection()
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
private fun liveTest(
    random: Random = NO_WAIT,
    body: suspend Setup.() -> Unit,
) {
    val test = TestScope()
    val result = test.async { Setup(test, random).body() }
    do {
        val before = test.currentTime
        test.runCurrent()
    } while (result.isActive && test.currentTime > before)
    assertTrue(result.isCompleted, "The test waits for something that never comes")
    result.getCompleted()
}

class LivePriceRestWaitTest {
    @Test
    fun `L-21 a new LivePrice starts on main with zero switches`() =
        liveTest {
            assertEquals(LiveHost(onBackup = false, switches = 0), livePrice.host.value)
            assertEquals(Duration.ZERO, livePrice.waitLeft())

            livePrice.enterForeground()
            val connection = nextConnection()

            assertEquals(MAIN, connection.address)
            assertEquals(listOf(MAIN), socket.addresses)
            assertEquals(LiveHost(onBackup = false, switches = 0), livePrice.host.value)
        }

    @Test
    fun `L-21 three failures move to the backup host and three more move back`() =
        liveTest {
            livePrice.enterForeground()
            val first = nextConnection()
            assertEquals(MAIN, first.address)

            first.deliver(SocketEvent.Closed)
            val second = nextConnection()
            assertEquals(MAIN, second.address)
            assertEquals(LiveHost(onBackup = false, switches = 0), livePrice.host.value)

            second.deliver(SocketEvent.Closed)
            val third = nextConnection()
            assertEquals(MAIN, third.address)
            assertEquals(LiveHost(onBackup = false, switches = 0), livePrice.host.value)

            third.deliver(SocketEvent.Closed)
            val backupFirst = nextConnection()
            assertEquals(BACKUP, backupFirst.address)
            assertEquals(LiveHost(onBackup = true, switches = 1), livePrice.host.value)

            backupFirst.deliver(SocketEvent.Closed)
            val backupSecond = nextConnection()
            assertEquals(BACKUP, backupSecond.address)
            assertEquals(LiveHost(onBackup = true, switches = 1), livePrice.host.value)

            backupSecond.deliver(SocketEvent.Closed)
            val backupThird = nextConnection()
            assertEquals(BACKUP, backupThird.address)
            assertEquals(LiveHost(onBackup = true, switches = 1), livePrice.host.value)

            backupThird.deliver(SocketEvent.Closed)
            val mainAgain = nextConnection()
            assertEquals(MAIN, mainAgain.address)
            assertEquals(LiveHost(onBackup = false, switches = 2), livePrice.host.value)
            assertEquals(
                listOf(MAIN, MAIN, MAIN, BACKUP, BACKUP, BACKUP, MAIN),
                socket.addresses,
            )
        }

    @Test
    fun `L-21 a new LivePrice starts on main after another switched to backup`() =
        liveTest {
            livePrice.enterForeground()
            repeat(3) {
                val connection = nextConnection()
                assertEquals(MAIN, connection.address)
                connection.deliver(SocketEvent.Closed)
            }
            val backup = nextConnection()
            assertEquals(BACKUP, backup.address)
            assertEquals(LiveHost(onBackup = true, switches = 1), livePrice.host.value)

            val second = newLivePrice()
            assertEquals(LiveHost(onBackup = false, switches = 0), second.host.value)
            assertEquals(Duration.ZERO, second.waitLeft())
            second.enterForeground()
            run()

            assertEquals(MAIN, socket.addresses.last())
            assertEquals(LiveHost(onBackup = false, switches = 0), second.host.value)
            assertEquals(LiveHost(onBackup = true, switches = 1), livePrice.host.value)
        }

    @Test
    fun `L-20 a 429 wait is visible through waitLeft and L-21 it is not counted`() =
        refusedNotCounted(429)

    @Test
    fun `L-20 a 418 wait is visible through waitLeft and L-21 it is not counted`() =
        refusedNotCounted(418)

    private fun refusedNotCounted(status: Int) =
        liveTest {
            livePrice.enterForeground()
            val first = nextConnection()
            assertEquals(MAIN, first.address)

            first.deliver(SocketEvent.Refused(status, 120.seconds))
            run()
            assertEquals(120.seconds, livePrice.waitLeft())
            assertEquals(LiveHost(onBackup = false, switches = 0), livePrice.host.value)
            assertEquals(listOf(MAIN), socket.addresses)

            pass(30.seconds)
            assertEquals(90.seconds, livePrice.waitLeft())
            assertEquals(listOf(MAIN), socket.addresses)

            pass(90.seconds)
            val second = nextConnection()
            assertEquals(MAIN, second.address)
            assertEquals(Duration.ZERO, livePrice.waitLeft())

            second.deliver(SocketEvent.Closed)
            val third = nextConnection()
            assertEquals(MAIN, third.address)

            third.deliver(SocketEvent.Closed)
            val fourth = nextConnection()
            assertEquals(MAIN, fourth.address)
            assertEquals(LiveHost(onBackup = false, switches = 0), livePrice.host.value)

            fourth.deliver(SocketEvent.Closed)
            val backup = nextConnection()
            assertEquals(BACKUP, backup.address)
            assertEquals(LiveHost(onBackup = true, switches = 1), livePrice.host.value)
        }

    @Test
    fun `L-20 a rest asked wait holds the socket and waitLeft counts down`() =
        liveTest {
            livePrice.restAskedToWait(120.seconds)
            livePrice.restAskedToWait(30.seconds)
            assertEquals(120.seconds, livePrice.waitLeft())

            livePrice.enterForeground()
            run()
            assertTrue(socket.addresses.isEmpty(), "${socket.addresses}")

            pass(30.seconds)
            assertEquals(90.seconds, livePrice.waitLeft())
            assertTrue(socket.addresses.isEmpty(), "${socket.addresses}")

            pass(89_999.milliseconds)
            assertEquals(1.milliseconds, livePrice.waitLeft())
            assertTrue(socket.addresses.isEmpty(), "${socket.addresses}")

            pass(1.milliseconds)
            val connection = nextConnection()
            assertEquals(MAIN, connection.address)
            assertEquals(Duration.ZERO, livePrice.waitLeft())
        }

    @Test
    fun `L-19 and L-20 a returning network does not shorten a rest wait`() =
        liveTest {
            livePrice.restAskedToWait(120.seconds)
            livePrice.enterForeground()
            run()

            online.value = false
            run()
            online.value = true
            run()
            assertEquals(120.seconds, livePrice.waitLeft())
            assertTrue(socket.addresses.isEmpty(), "${socket.addresses}")

            pass(60.seconds)
            online.value = false
            run()
            online.value = true
            run()
            assertEquals(60.seconds, livePrice.waitLeft())
            assertTrue(socket.addresses.isEmpty(), "${socket.addresses}")

            pass(59_999.milliseconds)
            assertTrue(socket.addresses.isEmpty(), "${socket.addresses}")

            pass(1.milliseconds)
            val connection = nextConnection()
            assertEquals(MAIN, connection.address)
            assertEquals(Duration.ZERO, livePrice.waitLeft())
        }

    @Test
    fun `L-20 the longer wait wins between socket and rest waits`() =
        liveTest {
            livePrice.enterForeground()
            val first = nextConnection()
            assertEquals(MAIN, first.address)
            first.deliver(SocketEvent.Refused(429, 120.seconds))
            run()
            assertEquals(120.seconds, livePrice.waitLeft())

            livePrice.restAskedToWait(30.seconds)
            assertEquals(120.seconds, livePrice.waitLeft())

            pass(60.seconds)
            assertEquals(60.seconds, livePrice.waitLeft())
            livePrice.restAskedToWait(200.seconds)
            assertEquals(200.seconds, livePrice.waitLeft())

            pass(199_999.milliseconds)
            assertEquals(1.milliseconds, livePrice.waitLeft())
            assertEquals(listOf(MAIN), socket.addresses)

            pass(1.milliseconds)
            val second = nextConnection()
            assertEquals(MAIN, second.address)
            assertEquals(Duration.ZERO, livePrice.waitLeft())
            assertEquals(LiveHost(onBackup = false, switches = 0), livePrice.host.value)
        }

    @Test
    fun `L-20 an interval change waits for a rest wait before sending messages`() =
        liveTest {
            livePrice.enterForeground()
            val connection = nextConnection()
            assertEquals(MAIN, connection.address)
            connection.deliver(SocketEvent.Open)
            run()
            var id = 1L
            connection.deliver(trade(id = id.toString()))
            run()
            assertEquals(PRICE, livePrice.takePrice())

            livePrice.restAskedToWait(30.seconds)
            livePrice.changeInterval("1h")
            run()

            repeat(5) {
                pass(5.seconds)
                id += 1
                connection.deliver(trade(id = id.toString()))
                run()
                assertEquals(PRICE, livePrice.takePrice())
            }
            pass(4_999.milliseconds)
            assertTrue(connection.sent.isEmpty(), "${connection.sent}")
            assertEquals(PRICE, livePrice.takePrice())

            pass(1_001.milliseconds)
            assertEquals(
                listOf(
                    """{"method":"UNSUBSCRIBE","params":["btcusdt@kline_15m"],"id":1}""",
                    """{"method":"SUBSCRIBE","params":["btcusdt@kline_1h"],"id":2}""",
                ),
                connection.sent,
            )
            assertEquals(PRICE, livePrice.takePrice())
            assertEquals(LiveHost(onBackup = false, switches = 0), livePrice.host.value)
        }

    @Test
    fun `L-20 and L-21 rest waits while Live keep trading and never switch host`() =
        liveTest {
            livePrice.enterForeground()
            val connection = nextConnection()
            assertEquals(MAIN, connection.address)
            connection.deliver(SocketEvent.Open)
            run()
            var id = 1L
            connection.deliver(trade(id = id.toString()))
            pass(250.milliseconds)
            assertEquals(PRICE, livePrice.takePrice())
            assertEquals(PriceState.Live(PRICE), livePrice.state.value)

            repeat(3) { livePrice.restAskedToWait(120.seconds) }
            run()
            assertEquals(120.seconds, livePrice.waitLeft())
            assertEquals(PRICE, livePrice.takePrice())
            assertEquals(PriceState.Live(PRICE), livePrice.state.value)
            assertEquals(LiveHost(onBackup = false, switches = 0), livePrice.host.value)

            repeat(24) {
                pass(5.seconds)
                id += 1
                connection.deliver(trade(id = id.toString()))
                run()
                assertEquals(PRICE, livePrice.takePrice())
                assertEquals(LiveHost(onBackup = false, switches = 0), livePrice.host.value)
            }
            pass(250.milliseconds)
            id += 1
            assertTrue(connection.deliver(trade(id = id.toString())))
            run()

            assertEquals(PRICE, livePrice.takePrice())
            assertEquals(PriceState.Live(PRICE), livePrice.state.value)
            assertEquals(Duration.ZERO, livePrice.waitLeft())
            assertEquals(LiveHost(onBackup = false, switches = 0), livePrice.host.value)
            assertEquals(listOf(MAIN), socket.addresses)
        }

    @Test
    fun `L-21 offline failures never switch host`() =
        liveTest {
            online.value = false
            run()
            livePrice.enterForeground()
            val first = nextConnection()
            assertEquals(MAIN, first.address)

            first.deliver(SocketEvent.Closed)
            val second = nextConnection()
            assertEquals(MAIN, second.address)
            assertEquals(LiveHost(onBackup = false, switches = 0), livePrice.host.value)

            second.deliver(SocketEvent.Closed)
            val third = nextConnection()
            assertEquals(MAIN, third.address)
            assertEquals(LiveHost(onBackup = false, switches = 0), livePrice.host.value)

            third.deliver(SocketEvent.Closed)
            val fourth = nextConnection()
            assertEquals(MAIN, fourth.address)
            assertEquals(LiveHost(onBackup = false, switches = 0), livePrice.host.value)
            assertEquals(listOf(MAIN, MAIN, MAIN, MAIN), socket.addresses)
        }

    @Test
    fun `L-17 waits grow across switches and a 429 leaves the next wait unchanged`() =
        liveTest(random = LONGEST_WAIT) {
            livePrice.enterForeground()
            val first = nextConnection()
            assertEquals(MAIN, first.address)

            first.deliver(SocketEvent.Closed)
            run()
            pass(999.milliseconds)
            assertEquals(listOf(MAIN), socket.addresses)
            pass(1.milliseconds)
            val second = nextConnection()
            assertEquals(MAIN, second.address)

            second.deliver(SocketEvent.Closed)
            run()
            pass(1_999.milliseconds)
            assertEquals(listOf(MAIN, MAIN), socket.addresses)
            pass(1.milliseconds)
            val third = nextConnection()
            assertEquals(MAIN, third.address)

            third.deliver(SocketEvent.Closed)
            run()
            assertEquals(LiveHost(onBackup = true, switches = 1), livePrice.host.value)
            pass(3_999.milliseconds)
            assertEquals(listOf(MAIN, MAIN, MAIN), socket.addresses)
            pass(1.milliseconds)
            val backupFirst = nextConnection()
            assertEquals(BACKUP, backupFirst.address)

            backupFirst.deliver(SocketEvent.Refused(429, 120.seconds))
            run()
            assertEquals(120.seconds, livePrice.waitLeft())
            pass(119_999.milliseconds)
            assertEquals(listOf(MAIN, MAIN, MAIN, BACKUP), socket.addresses)
            pass(1.milliseconds)
            val backupSecond = nextConnection()
            assertEquals(BACKUP, backupSecond.address)

            backupSecond.deliver(SocketEvent.Closed)
            run()
            assertEquals(LiveHost(onBackup = true, switches = 1), livePrice.host.value)
            pass(7_999.milliseconds)
            assertEquals(listOf(MAIN, MAIN, MAIN, BACKUP, BACKUP), socket.addresses)
            pass(1.milliseconds)
            val backupThird = nextConnection()
            assertEquals(BACKUP, backupThird.address)
            assertEquals(LiveHost(onBackup = true, switches = 1), livePrice.host.value)
        }
}
