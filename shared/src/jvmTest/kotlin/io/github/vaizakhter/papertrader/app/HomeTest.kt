package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.money.Amount
import io.github.vaizakhter.papertrader.money.Cents
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Region
import io.github.vaizakhter.papertrader.money.Side
import io.github.vaizakhter.papertrader.price.LivePrice
import io.github.vaizakhter.papertrader.price.Network
import io.github.vaizakhter.papertrader.price.PriceStatus
import io.github.vaizakhter.papertrader.price.Socket
import io.github.vaizakhter.papertrader.price.SocketEvent
import io.github.vaizakhter.papertrader.storage.LastPrice
import io.github.vaizakhter.papertrader.storage.OrderRequest
import io.github.vaizakhter.papertrader.storage.TestPhone
import io.github.vaizakhter.papertrader.storage.testLedger
import io.github.vaizakhter.papertrader.storage.walletRows
import io.github.vaizakhter.papertrader.storage.withDatabase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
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
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

// The examples of the specs: US separators and a 24-hour clock, in UTC.
private val REGION = Region('.', ',', 3, 3, clock24 = true, offsetAt = { 0.hours })

// F-25: the app starts at 14:32:00 on the fake clock.
private val START = Instant.parse("2026-12-31T14:32:00Z")

// The price of "Worked money examples".
private const val PRICE = 5_107_505L

class HomeTest {
    private val folders = mutableListOf<File>()
    private val apps = mutableListOf<App>()

    @AfterTest
    fun deleteFolders() {
        folders.forEach { it.deleteRecursively() }
    }

    private fun phone(): TestPhone =
        TestPhone(Files.createTempDirectory("home").toFile().also { folders += it })

    // $500.00 at $50,100.00 buys 0.00998003 BTC (B-7), at $51,900.00 it buys 0.00963391 (F-75).
    private suspend fun TestScope.holding(
        buyPrice: Long,
        lastPrice: Long = PRICE,
    ): TestPhone {
        val phone = phone()
        phone.time = START
        phone.dispatcher = StandardTestDispatcher(testScheduler)
        val ledger = testLedger(phone)
        ledger.open()
        val order = OrderRequest("one", Side.Buy, Amount.Usd(Cents(50_000)), wholeBalance = false)
        ledger.save(order, Price(buyPrice))
        ledger.saveLastPrice(LastPrice(Price(lastPrice), START))
        phone.closeApp()
        return phone
    }

    // `runTest` never ends while an app keeps retrying, so a failed test must close its app too.
    private fun homeTest(body: suspend TestScope.() -> Unit) =
        runTest {
            try {
                body()
            } finally {
                apps.forEach { it.close() }
                apps.clear()
            }
        }

    private fun TestScope.app(phone: TestPhone) = App(this, phone).also { apps += it }

    @Test
    fun `F-73 a new user sees 10,000 dollars twice and no BTC, before any price`() =
        homeTest {
            val app = app(phone())

            app.open()

            assertEquals(
                Portfolio.Ready(
                    total = "$10,000.00",
                    isTotalQuiet = false,
                    line = PortfolioLine.Same("$0.00"),
                    usd = "$10,000.00",
                    btc = "0.00000000 BTC",
                ),
                app.portfolio,
            )
            assertEquals(PriceCard(null, null, PriceStatus.Connecting, null), app.card)
        }

    @Test
    fun `F-94 nothing is shown as an amount while the data is loading`() =
        homeTest {
            val app = app(phone())

            val before = app.portfolio
            app.open()

            assertEquals(Portfolio.Loading, before)
            assertEquals(Portfolio.Loading, app.seen.first().portfolio)
        }

    @Test
    fun `B-7 F-74 F-75 a profit is the total rounded down and the rise since start`() =
        homeTest {
            val app = app(holding(5_010_000))
            app.open()

            app.price(PRICE)

            // 950,000 + floor(998,003 x 5,107,505 / 100,000,000) = 1,000,973 cents.
            assertEquals(
                Portfolio.Ready(
                    "$10,009.73",
                    false,
                    PortfolioLine.Up("$9.73"),
                    "$9,500.00",
                    "0.00998003 BTC",
                ),
                app.portfolio,
            )
            assertEquals(PriceCard("$51,075.05", null, PriceStatus.Live, null), app.card)
        }

    @Test
    fun `F-75 a loss shows how much was lost`() =
        homeTest {
            val app = app(holding(5_190_000))
            app.open()

            app.price(PRICE)

            val ready = app.portfolio as Portfolio.Ready
            assertEquals("$9,992.05", ready.total)
            assertEquals(PortfolioLine.Down("$7.95"), ready.line)
        }

    @Test
    fun `F-74 the total follows the price and the arrow keeps the last change`() =
        homeTest {
            val app = app(holding(5_010_000))
            app.open()
            app.price(PRICE)

            app.price(6_000_000)
            val up = app.home
            app.price(6_000_000)
            val same = app.home
            app.price(PRICE)
            val down = app.home

            // 950,000 + floor(998,003 x 6,000,000 / 100,000,000) = 1,009,880 cents.
            assertEquals("$10,098.80", (up.portfolio as Portfolio.Ready).total)
            assertEquals(PriceDirection.Up, up.card.direction)
            assertEquals(PriceDirection.Up, same.card.direction)
            assertEquals(PriceDirection.Down, down.card.direction)
            assertEquals("$10,009.73", (down.portfolio as Portfolio.Ready).total)
        }

    @Test
    fun `F-26 without a price the saved value shows quiet with its time`() =
        homeTest {
            val app = app(holding(5_010_000))
            app.network.value = false

            app.open()

            assertEquals(
                Portfolio.Ready(
                    "$10,009.73",
                    true,
                    PortfolioLine.AsOf("14:32"),
                    "$9,500.00",
                    "0.00998003 BTC",
                ),
                app.portfolio,
            )
            assertEquals(PriceCard("$51,075.05", null, PriceStatus.Offline, null), app.card)
        }

    // Design, decision 5. The same price again is a good price too.
    @Test
    fun `F-26 the time of the value is when the last good price arrived`() =
        homeTest {
            val app = app(holding(5_010_000))
            app.clockJump = 58.seconds
            app.open()
            app.price(PRICE)
            app.price(6_000_000)
            app.pass(5.seconds)
            app.price(6_000_000)

            app.pass(11.seconds)

            val ready = app.portfolio as Portfolio.Ready
            assertEquals(PortfolioLine.AsOf("14:33"), ready.line)
            assertEquals("$10,098.80", ready.total)
            assertEquals(true, ready.isTotalQuiet)
            assertNull(app.card.direction)
        }

    @Test
    fun `F-73 with 0 BTC a price that is not live changes nothing about the total`() =
        homeTest {
            val app = app(phone())
            app.open()
            app.price(PRICE)

            app.pass(11.seconds)

            val ready = app.portfolio as Portfolio.Ready
            assertEquals(PortfolioLine.Same("$0.00"), ready.line)
            assertEquals(false, ready.isTotalQuiet)
        }

    // C-39 and 2.5: without a first price, and 10 s after the last one, the price is not live.
    @Test
    fun `C-39 the chart fades exactly while the price is not live`() =
        homeTest {
            val app = app(phone())
            app.open()
            val faded = mutableListOf(app.home.chart.isFaded)

            app.price(PRICE)
            faded += app.home.chart.isFaded
            app.pass(11.seconds)
            faded += app.home.chart.isFaded

            assertEquals(listOf(true, false, true), faded)
        }

    @Test
    fun `F-94 a database that does not open gives the problem and no amounts`() =
        homeTest {
            val phone = phone()
            phone.opensDatabase = false
            val app = app(phone)

            app.open()
            app.price(PRICE)

            assertEquals(Portfolio.Failed(DataProblem.CannotOpen), app.portfolio)
            assertEquals("$51,075.05", app.card.price)
        }

    @Test
    fun `X-16 balances that do not match the history give the problem`() =
        homeTest {
            val phone = holding(5_010_000)
            phone.sql("UPDATE wallet SET usd = usd + 1")
            val app = app(phone)

            app.open()

            assertEquals(Portfolio.Failed(DataProblem.DoesNotMatch), app.portfolio)
        }

    @Test
    fun `X-12 an order row with an unknown side cannot be read`() =
        homeTest {
            val phone = holding(5_010_000)
            phone.sql(
                "PRAGMA ignore_check_constraints = ON",
                "INSERT INTO orders " +
                    "(id, status, side, asked_unit, asked, usd, btc, price, at, " +
                    "usd_after, btc_after) " +
                    "VALUES ('two', 'filled', 'hold', 'usd', 1, 1, 1, 1, 0, 1, 1)",
            )
            val app = app(phone)

            app.open()

            assertEquals(Portfolio.Failed(DataProblem.CannotOpen), app.portfolio)
        }

    @Test
    fun `F-95 Try again shows loading and then the data or the message again`() =
        homeTest {
            val phone = phone()
            phone.opensDatabase = false
            val app = app(phone)
            app.open()

            app.act { tryAgain() }
            val again = app.seen.takeLast(2).map { it.portfolio }
            phone.opensDatabase = true
            app.act { tryAgain() }

            val failed = Portfolio.Failed(DataProblem.CannotOpen)
            assertEquals(listOf(Portfolio.Loading, failed), again)
            assertEquals("$10,000.00", (app.portfolio as Portfolio.Ready).total)
        }

    @Test
    fun `F-95 Start fresh gives a new user`() =
        homeTest {
            val phone = holding(5_010_000)
            phone.sql("UPDATE wallet SET usd = usd + 1")
            val app = app(phone)
            app.open()

            app.act { startFresh() }

            val ready = app.portfolio as Portfolio.Ready
            assertEquals("$10,000.00", ready.total)
            assertEquals("0.00000000 BTC", ready.btc)
            assertEquals(true, phone.oldData.exists())
        }

    @Test
    fun `F-95 Start fresh does nothing while the data is fine`() =
        homeTest {
            val phone = holding(5_010_000)
            val app = app(phone)
            app.open()

            app.act { startFresh() }

            assertEquals("0.00998003 BTC", (app.portfolio as Portfolio.Ready).btc)
            assertEquals(false, phone.oldData.exists())
        }

    @Test
    fun `F-25 the last price is saved at most every 5 s and on entering background`() =
        homeTest {
            val phone = phone()
            val app = app(phone)
            app.open()
            val saved = { walletRows(phone.database).single()[2] }

            app.price(1_000_000)
            val first = saved()
            app.pass(3.seconds)
            app.price(2_000_000)
            val early = saved()
            app.pass(2.seconds)
            app.price(3_000_000)
            val due = saved()
            app.price(4_000_000)
            val notYet = saved()
            app.act { enterBackground() }

            assertEquals(
                listOf<Long?>(1_000_000, 1_000_000, 3_000_000, 3_000_000, 4_000_000),
                listOf(first, early, due, notYet, saved()),
            )
        }

    @Test
    fun `F-25 a save that failed is tried again when the next one is due`() =
        homeTest {
            val phone = phone()
            val app = app(phone)
            app.open()
            phone.sql(
                "CREATE TRIGGER full BEFORE UPDATE ON wallet BEGIN SELECT RAISE(ABORT, 'full'); END",
            )
            app.price(1_000_000)
            phone.sql("DROP TRIGGER full")
            val saved = { walletRows(phone.database).single()[2] }

            app.price(2_000_000)
            val early = saved()
            app.pass(5.seconds)
            app.price(3_000_000)

            assertEquals(listOf<Long?>(null, 3_000_000), listOf(early, saved()))
        }

    @Test
    fun `F-97 a new region writes all text again and keeps the values`() =
        homeTest {
            val app = app(holding(5_010_000))
            app.network.value = false
            app.open()

            app.act { changeRegion(Region(',', '.', 3, 3, clock24 = false, { 1.hours })) }

            assertEquals(
                Portfolio.Ready(
                    "$10.009,73",
                    true,
                    PortfolioLine.AsOf("3:32 PM"),
                    "$9.500,00",
                    "0,00998003 BTC",
                ),
                app.portfolio,
            )
            assertEquals("$51.075,05", app.card.price)
        }

    @Test
    fun `F-96 the number of the question follows a new region`() =
        homeTest {
            val app = app(phone())
            app.open()
            val before = app.home.startingBalance

            app.act { changeRegion(Region(',', '.', 3, 3, clock24 = false, { 1.hours })) }

            assertEquals(listOf("$10,000", "$10.000"), listOf(before, app.home.startingBalance))
        }

    // 2.3 and design: 14:32:00 plus 60 s is 14:33, worked out once when it begins.
    @Test
    fun `L-13 the retry time stays the same while the wait goes on`() =
        homeTest {
            val app = app(phone())
            app.clockJump = (-30).seconds
            app.open()
            app.deliver(SocketEvent.Refused(429, 60.seconds))
            val first = app.card.retryTime

            app.pass(30.seconds)
            app.act { changeRegion(REGION.copy(decimalPoint = ',')) }

            assertEquals(listOf("14:33", "14:33"), listOf(first, app.card.retryTime))
        }
}

private fun TestPhone.sql(vararg statements: String) =
    withDatabase(database) { statement -> statements.forEach { statement.execute(it) } }

private class OneSocket : Socket {
    val events = Channel<SocketEvent>(Channel.UNLIMITED)

    override fun connect(
        address: String,
        send: Flow<String>,
    ): Flow<SocketEvent> =
        flow {
            for (event in events) {
                emit(event)
                if (event is SocketEvent.Refused) break
            }
        }
}

@OptIn(ExperimentalCoroutinesApi::class)
private class App(
    private val test: TestScope,
    phone: TestPhone,
) {
    val network = MutableStateFlow(true)
    val seen = mutableListOf<HomeState>()
    var clockJump = Duration.ZERO
    private val socket = OneSocket()
    private var isOpen = false
    private var tradeId = 0L
    private val clock =
        object : Clock {
            override fun now() = START + clockJump + test.testScheduler.currentTime.milliseconds
        }
    private val paperTrader: PaperTrader

    val home get() = paperTrader.home.value
    val portfolio get() = home.portfolio
    val card get() = home.card

    init {
        val dispatcher = StandardTestDispatcher(test.testScheduler)
        phone.time = START
        phone.dispatcher = dispatcher
        val online =
            object : Network {
                override val online = network
            }
        val livePrice =
            LivePrice(
                socket,
                online,
                test.testScheduler.timeSource,
                dispatcher,
                Random(1),
                "btcusdt",
            )
        val chart = testChart(livePrice, online, dispatcher, clock)
        paperTrader =
            PaperTrader(testLedger(phone), livePrice, chart, clock, REGION, dispatcher) {}
        test.backgroundScope.launch(UnconfinedTestDispatcher(test.testScheduler)) {
            paperTrader.home.collect { seen += it }
        }
    }

    // A screen changes at most 4 times a second.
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
        socket.events.trySend(event)
        pass()
    }

    // 2.8: `p` is the price in dollars as text, and `a` is the trade ID.
    fun price(cents: Long) {
        if (!isOpen) {
            deliver(SocketEvent.Open)
            isOpen = true
        }
        val dollars = "${cents / 100}.${(cents % 100).toString().padStart(2, '0')}"
        deliver(
            SocketEvent.Text(
                """{"stream":"btcusdt@aggTrade","data":{"e":"aggTrade","s":"BTCUSDT",""" +
                    """"a":${++tradeId},"p":"$dollars"}}""",
            ),
        )
    }

    fun close() {
        paperTrader.close()
        test.runCurrent()
    }
}
