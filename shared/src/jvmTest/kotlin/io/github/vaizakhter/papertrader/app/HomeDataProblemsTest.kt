package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.money.Amount
import io.github.vaizakhter.papertrader.money.Cents
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Region
import io.github.vaizakhter.papertrader.money.Side
import io.github.vaizakhter.papertrader.price.LivePrice
import io.github.vaizakhter.papertrader.price.Network
import io.github.vaizakhter.papertrader.price.Socket
import io.github.vaizakhter.papertrader.price.SocketEvent
import io.github.vaizakhter.papertrader.storage.OrderRequest
import io.github.vaizakhter.papertrader.storage.TestPhone
import io.github.vaizakhter.papertrader.storage.testLedger
import io.github.vaizakhter.papertrader.storage.withDatabase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.io.File
import java.nio.file.Files
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

private val START = Instant.parse("2026-12-31T14:32:00Z")

class HomeDataProblemsTest {
    private val folder: File = Files.createTempDirectory("home").toFile()
    private val phone = TestPhone(folder).also { it.time = START }

    @AfterTest
    fun deleteFolder() {
        folder.deleteRecursively()
    }

    @Test
    fun `F-95 F-35 Try again keeps the balances and moves no file`() =
        homeTest {
            buyBtc()
            phone.opensDatabase = false
            open()
            phone.opensDatabase = true

            act { tryAgain() }

            // $500.00 at $50,100.00 buys 0.00998003 BTC (B-7).
            assertEquals("0.00998003 BTC", (portfolio as Portfolio.Ready).btc)
            assertFalse(phone.oldData.exists())
        }

    @Test
    fun `SM-1 a second foreground does not open the database again`() =
        homeTest {
            buyBtc()
            open()
            phone.opensDatabase = false

            act { enterBackground() }
            open()

            assertEquals("0.00998003 BTC", (portfolio as Portfolio.Ready).btc)
        }

    @Test
    fun `F-95 Try again shows the gray bars from the tap`() = grayBarsAfter { tryAgain() }

    @Test
    fun `F-95 Start fresh shows the gray bars from the tap`() = grayBarsAfter { startFresh() }

    @Test
    fun `F-26 as of is the time of the newest price, also one that was not saved`() =
        homeTest {
            buyBtc()
            phone.sql(
                "CREATE TRIGGER full BEFORE UPDATE ON wallet BEGIN SELECT RAISE(ABORT, 'full'); END",
            )
            open()
            clockJump = 2.minutes

            deliver(SocketEvent.Open)
            deliver(
                SocketEvent.Text(
                    """{"stream":"btcusdt@aggTrade","data":{"e":"aggTrade","s":"BTCUSDT",""" +
                        """"a":1,"p":"51075.05"}}""",
                ),
            )
            pass(11_000.milliseconds)

            assertEquals(PortfolioLine.AsOf("14:34"), (portfolio as Portfolio.Ready).line)
        }

    @Test
    fun `F-26 as of is the time of the saved price and not of the opening`() =
        homeTest {
            buyBtc()
            clockJump = 2.minutes

            open()

            assertEquals(PortfolioLine.AsOf("14:32"), (portfolio as Portfolio.Ready).line)
        }

    // A database that still fails, so that nothing but the tap itself can bring the gray bars.
    private fun grayBarsAfter(tap: PaperTrader.() -> Unit) =
        homeTest {
            phone.opensDatabase = false
            open()
            val before = seen.size

            act(tap)

            val failed = Portfolio.Failed(DataProblem.CannotOpen)
            assertEquals(listOf(Portfolio.Loading, failed), seen.drop(before))
        }

    // `runTest` never ends while the app keeps retrying, so a failed test must close it too.
    private fun homeTest(body: suspend ProblemsApp.() -> Unit) =
        runTest {
            val app = ProblemsApp(this, phone)
            try {
                app.body()
            } finally {
                app.close()
            }
        }
}

private fun TestPhone.sql(statement: String) = withDatabase(database) { it.execute(statement) }

@OptIn(ExperimentalCoroutinesApi::class)
private class ProblemsApp(
    private val test: TestScope,
    private val phone: TestPhone,
) {
    val seen = mutableListOf<Portfolio>()
    var clockJump = Duration.ZERO
    private val events = Channel<SocketEvent>(Channel.UNLIMITED)
    private val dispatcher = StandardTestDispatcher(test.testScheduler)
    private val paperTrader: PaperTrader
    val portfolio get() = paperTrader.home.value.portfolio

    init {
        phone.dispatcher = dispatcher
        val socket =
            object : Socket {
                override fun connect(
                    address: String,
                    send: Flow<String>,
                ): Flow<SocketEvent> = events.consumeAsFlow()
            }
        val network =
            object : Network {
                override val online = MutableStateFlow(true)
            }
        val time = test.testScheduler.timeSource
        val livePrice = LivePrice(socket, network, time, dispatcher, Random(1), "btcusdt")
        val clock =
            object : Clock {
                override fun now() = START + clockJump + test.testScheduler.currentTime.milliseconds
            }
        val region = Region('.', ',', 3, 3, clock24 = true, offsetAt = { 0.hours })
        val chart = testChart(livePrice, network, dispatcher, clock)
        paperTrader =
            PaperTrader(testLedger(phone), livePrice, chart, clock, region, dispatcher) {}
        test.backgroundScope.launch(UnconfinedTestDispatcher(test.testScheduler)) {
            paperTrader.home.collect { if (seen.lastOrNull() != it.portfolio) seen += it.portfolio }
        }
    }

    suspend fun buyBtc() {
        val ledger = testLedger(phone)
        ledger.open()
        val order = OrderRequest("one", Side.Buy, Amount.Usd(Cents(50_000)), wholeBalance = false)
        ledger.save(order, Price(5_010_000))
        phone.closeApp()
    }

    fun pass(time: Duration = 300.milliseconds) {
        test.advanceTimeBy(time)
        test.runCurrent()
    }

    fun act(action: PaperTrader.() -> Unit) {
        paperTrader.action()
        pass()
    }

    fun open() = act { enterForeground() }

    fun deliver(event: SocketEvent) {
        events.trySend(event)
        pass()
    }

    fun close() {
        paperTrader.close()
        test.runCurrent()
    }
}
