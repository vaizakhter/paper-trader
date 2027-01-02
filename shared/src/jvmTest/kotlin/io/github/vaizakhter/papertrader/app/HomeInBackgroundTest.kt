package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.money.Region
import io.github.vaizakhter.papertrader.price.LivePrice
import io.github.vaizakhter.papertrader.price.Network
import io.github.vaizakhter.papertrader.price.Socket
import io.github.vaizakhter.papertrader.price.SocketEvent
import io.github.vaizakhter.papertrader.storage.TestPhone
import io.github.vaizakhter.papertrader.storage.testLedger
import io.github.vaizakhter.papertrader.storage.walletRows
import io.github.vaizakhter.papertrader.storage.withDatabase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.io.File
import java.nio.file.Files
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class HomeInBackgroundTest {
    private val folder: File = Files.createTempDirectory("home").toFile()
    private val phone = TestPhone(folder)
    private val events = Channel<SocketEvent>(Channel.UNLIMITED)
    private var openSockets = 0
    private val awakeFor = mutableListOf<Job>()

    @AfterTest
    fun deleteFolder() {
        folder.deleteRecursively()
    }

    @Test
    fun `X-8 F-25 the last price is saved first, and then the app disconnects`() =
        homeTest { app ->
            openWithTwoPrices(app)
            val socketsDuringSave = mutableListOf<Int>()
            phone.beforeEachStep = { socketsDuringSave += openSockets }

            app.enterBackground()
            pass()

            assertEquals(51_076_00L, walletRows(phone.database).single()[2])
            assertEquals(setOf(1), socketsDuringSave.toSet())
            assertEquals(0, openSockets)
        }

    @Test
    fun `X-8 iOS is asked for time until the last price is saved`() =
        homeTest { app ->
            openWithTwoPrices(app)
            val wasAwake = mutableListOf<Boolean>()
            phone.beforeEachStep = { wasAwake += awakeFor.singleOrNull()?.isActive == true }

            app.enterBackground()
            pass()

            assertEquals(setOf(true), wasAwake.toSet())
            assertTrue(awakeFor.single().isCompleted)
        }

    @Test
    fun `F-37 X-8 closing the app during a save waits until the price is saved`() =
        homeTest { app ->
            openWithTwoPrices(app)
            var closing: Job? = null
            phone.beforeEachStep = { if (closing == null) closing = app.close() }

            app.enterBackground()
            pass()

            assertEquals(51_076_00L, walletRows(phone.database).single()[2])
            assertEquals(true, closing?.isCompleted)
            assertNotNull(phone.drivers.single().closedInPlace)
        }

    @Test
    fun `X-8 a return during the save leaves the app connected`() =
        homeTest { app ->
            openWithTwoPrices(app)

            app.enterBackground()
            app.enterForeground()
            pass()

            assertEquals(1, openSockets)
        }

    @Test
    fun `F-37 closing the app closes the database, and opening later does nothing`() =
        homeTest { app ->
            openWithTwoPrices(app)

            app.close()
            app.enterForeground()
            pass()

            assertNotNull(phone.drivers.single().closedInPlace)
            assertEquals(0, openSockets)
        }

    @Test
    fun `X-12 a saved price of 0 cannot be read`() = cannotOpenWithPrice(0)

    @Test
    fun `X-12 a saved price below 0 cannot be read`() = cannotOpenWithPrice(-1)

    private fun cannotOpenWithPrice(price: Long) =
        homeTest { app ->
            openWithTwoPrices(app)
            phone.closeApp()
            withDatabase(phone.database) { it.execute("UPDATE wallet SET last_price = $price") }
            val again = newApp()

            again.enterForeground()
            pass()
            val portfolio = again.home.value.portfolio
            again.close()

            assertEquals(Portfolio.Failed(DataProblem.CannotOpen), portfolio)
        }

    // Two prices within 5 s: only the first one is saved before the app leaves (F-25).
    private fun TestScope.openWithTwoPrices(app: PaperTrader) {
        app.enterForeground()
        pass()
        events.trySend(SocketEvent.Open)
        for ((id, dollars) in listOf("51075.00", "51076.00").withIndex()) {
            events.trySend(
                SocketEvent.Text(
                    """{"stream":"btcusdt@aggTrade","data":{"e":"aggTrade","s":"BTCUSDT",""" +
                        """"a":$id,"p":"$dollars"}}""",
                ),
            )
            pass()
        }
        assertEquals(51_075_00L, walletRows(phone.database).single()[2])
        assertEquals(1, openSockets)
    }

    private fun TestScope.pass() {
        advanceTimeBy(300.milliseconds)
        runCurrent()
    }

    private fun TestScope.newApp(): PaperTrader {
        val dispatcher = StandardTestDispatcher(testScheduler)
        phone.dispatcher = dispatcher
        val socket =
            object : Socket {
                override fun connect(
                    address: String,
                    send: Flow<String>,
                ): Flow<SocketEvent> =
                    flow {
                        openSockets++
                        try {
                            for (event in events) emit(event)
                        } finally {
                            openSockets--
                        }
                    }
            }
        val network =
            object : Network {
                override val online = MutableStateFlow(true)
            }
        val time = testScheduler.timeSource
        val livePrice = LivePrice(socket, network, time, dispatcher, Random(1), "btcusdt")
        val region = Region('.', ',', 3, 3, clock24 = true, offsetAt = { 0.hours })
        phone.time = Instant.parse("2026-12-31T14:32:00Z")
        val ledger = testLedger(phone)
        val chart = testChart(livePrice, network, dispatcher, phone.clock)
        return PaperTrader(
            ledger,
            livePrice,
            chart,
            phone.clock,
            region,
            dispatcher,
            awakeFor::add,
        ) {}
    }

    // `runTest` never ends while an app keeps retrying, so a failed test must close its app too.
    private fun homeTest(body: TestScope.(PaperTrader) -> Unit) =
        runTest {
            val app = newApp()
            try {
                body(app)
            } finally {
                app.close()
                runCurrent()
            }
        }
}
