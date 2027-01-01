package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.money.AmountUnit
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Side
import io.github.vaizakhter.papertrader.money.germany
import io.github.vaizakhter.papertrader.money.unitedStates
import io.github.vaizakhter.papertrader.orders.PRICE
import io.github.vaizakhter.papertrader.orders.PriceFeed
import io.github.vaizakhter.papertrader.orders.Share
import io.github.vaizakhter.papertrader.orders.usd
import io.github.vaizakhter.papertrader.price.PriceStatus
import io.github.vaizakhter.papertrader.storage.OrderRequest
import io.github.vaizakhter.papertrader.storage.TestPhone
import io.github.vaizakhter.papertrader.storage.testLedger
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

// $500.00 at this price buys 0.00998003 BTC (B-7).
private const val EARLIER_PRICE = 5_010_000L

class TicketStateTest {
    private val folder: File = Files.createTempDirectory("ticket").toFile()

    @AfterTest
    fun deleteFolder() {
        folder.deleteRecursively()
    }

    @Test
    fun `F-47 Buy opens empty in USD with the button off and no error`() =
        ticketTest {
            start()

            act { openTicket(Side.Buy) }

            assertEquals(
                TicketState(
                    side = Side.Buy,
                    unit = AmountUnit.Usd,
                    field = TicketNumber.Exact(""),
                    result = TicketNumber.About("0.00000000 BTC"),
                    market = PriceCard("$51,075.05", null, PriceStatus.Live, null),
                    available = "$10,000.00",
                    share = null,
                    isOrderOn = false,
                    isUnitSwitchOn = true,
                    areSharesOn = true,
                    problem = null,
                ),
                ticket,
            )
        }

    // B-4: $500.00 at $51,075.05 is 0.00978951 BTC.
    @Test
    fun `F-49 F-52 500 dollars shows about how much BTC and turns the button on`() =
        ticketTest {
            start()

            typeNew(Side.Buy, "500")

            assertEquals(TicketNumber.Exact("500"), ticket.field)
            assertEquals(TicketNumber.About("0.00978951 BTC"), ticket.result)
            assertOn()
        }

    @Test
    fun `F-47 Sell shows the BTC that is available and the other side clears the amount`() =
        ticketTest {
            start(boughtFor = 50_000)
            typeNew(Side.Buy, "500")
            act { switchUnit(AmountUnit.Btc) }

            act { switchSide(Side.Sell) }

            assertEquals(Side.Sell, ticket.side)
            assertEquals(AmountUnit.Btc, ticket.unit)
            assertEquals(TicketNumber.Exact(""), ticket.field)
            assertEquals(TicketNumber.About("$0.00"), ticket.result)
            assertEquals("0.00998003 BTC", ticket.available)
            assertOff(problem = null)
        }

    // 978,951 x 5,107,505 / 100,000,000 = 49,999.97 cents. A buy takes the cent above it, and a
    // sell gives the cent below it (M-4).
    @Test
    fun `F-48 a unit switch converts the amount and the total is that of the order`() =
        ticketTest {
            start(boughtFor = 50_000)
            typeNew(Side.Buy, "500")

            act { switchUnit(AmountUnit.Btc) }
            val buy = ticket
            act { switchSide(Side.Sell) }
            act { typeAmount("0.00978951") }

            assertEquals(TicketNumber.Exact("0.00978951"), buy.field)
            assertEquals(TicketNumber.About("$500.00"), buy.result)
            assertEquals(TicketNumber.About("$499.99"), ticket.result)
            assertOn()
        }

    // floor(998,003 / 2) = 499,001 and 499,001 x 5,107,505 / 100,000,000 = 25,486.50 cents.
    @Test
    fun `F-49 after a percentage the balance being spent is exact in both units`() =
        ticketTest {
            start(boughtFor = 50_000)
            act { openTicket(Side.Sell) }

            act { chooseShare(Share.Half) }
            val inUsd = ticket
            act { switchUnit(AmountUnit.Btc) }

            assertEquals(Share.Half, inUsd.share)
            assertEquals(TicketNumber.About("254.86"), inUsd.field)
            assertEquals(TicketNumber.Exact("0.00499001 BTC"), inUsd.result)
            assertEquals(Share.Half, ticket.share)
            assertEquals(TicketNumber.Exact("0.00499001"), ticket.field)
            assertEquals(TicketNumber.About("$254.86"), ticket.result)
            assertOn()
        }

    @Test
    fun `F-10 typing cancels the percentage`() =
        ticketTest {
            start()
            act { openTicket(Side.Buy) }
            act { chooseShare(Share.Quarter) }
            val chosen = ticket

            act { typeAmount("2500.0") }

            assertEquals(TicketNumber.Exact("2500.00"), chosen.field)
            assertEquals(Share.Quarter, chosen.share)
            assertEquals(TicketNumber.Exact("2500.0"), ticket.field)
            assertNull(ticket.share)
        }

    // $5.00 buys floor(500 x 100,000,000 / 5,107,505) = 9,789 satoshis, worth 499.97 cents.
    @Test
    fun `F-11 only Max sells a balance worth less than 5 dollars`() =
        ticketTest {
            start(boughtFor = 500, boughtAt = PRICE)
            act { openTicket(Side.Sell) }

            act { chooseShare(Share.Max) }
            assertOn()
            act { switchUnit(AmountUnit.Btc) }
            act { typeAmount("0.00009789") }

            assertOff(TicketProblem.UnderMinimum)
        }

    @Test
    fun `X-14 each amount that cannot be ordered gives its reason`() =
        ticketTest {
            start()
            val problems =
                mapOf(
                    "4.99" to TicketProblem.UnderMinimum,
                    "5.00" to null,
                    "10000.00" to null,
                    "10000.01" to TicketProblem.NotEnough,
                    "0" to TicketProblem.TooSmall,
                    "5.001" to TicketProblem.CheckAmount,
                )
            for ((text, problem) in problems) {
                typeNew(Side.Buy, text)

                assertEquals(problem, ticket.problem, text)
                assertEquals(problem == null, ticket.isOrderOn, text)
            }
        }

    @Test
    fun `X-14 a sell is checked against the BTC`() =
        ticketTest {
            start(boughtFor = 50_000)
            act { openTicket(Side.Sell) }
            act { switchUnit(AmountUnit.Btc) }

            act { typeAmount("0.00998003") }
            assertOn()
            act { typeAmount("0.00998004") }

            assertOff(TicketProblem.NotEnough)
        }

    @Test
    fun `F-50 a pasted text that is no amount stays and is refused`() =
        ticketTest {
            start()
            act { openTicket(Side.Buy) }

            act { pasteAmount("abc") }
            assertEquals(TicketNumber.Exact("abc"), ticket.field)
            assertOff(TicketProblem.CheckAmount)
            act { pasteAmount("$1,500") }

            assertEquals(TicketNumber.Exact("1500"), ticket.field)
            assertOn()
        }

    @Test
    fun `F-51 F-52 with nothing to sell the percentages are off and the reason shows`() =
        ticketTest {
            start()

            act { openTicket(Side.Sell) }

            assertOff(TicketProblem.NothingToSpend)
            assertFalse(ticket.areSharesOn)
            assertTrue(ticket.isUnitSwitchOn)
        }

    @Test
    fun `F-51 a lost connection turns everything but typing off until the next price`() =
        ticketTest {
            start()
            typeNew(Side.Buy, "500")

            feed.drop()
            pass()
            val lost = ticket
            act { switchUnit(AmountUnit.Btc) }
            act { chooseShare(Share.Max) }
            act { typeAmount("600") }

            assertEquals(TicketNumber.Exact("500"), lost.field)
            for (state in listOf(lost, ticket)) {
                assertEquals(TicketNumber.NoNumber, state.result)
                assertEquals(PriceStatus.Reconnecting, state.market.status)
                assertEquals(TicketProblem.PriceNotLive, state.problem)
                assertFalse(state.isOrderOn || state.isUnitSwitchOn || state.areSharesOn)
            }
            assertEquals(AmountUnit.Usd, ticket.unit)
            assertEquals(TicketNumber.Exact("600"), ticket.field)

            pass(5.seconds)
            price(PRICE)
            assertOn()
            assertTrue(ticket.isUnitSwitchOn && ticket.areSharesOn)
        }

    @Test
    fun `L-3 the button goes off when the price is 10 s old`() =
        ticketTest {
            start()
            typeNew(Side.Buy, "500")
            price(PRICE)

            pass(9.seconds)
            assertOn()
            pass(1.seconds)

            assertOff(TicketProblem.PriceNotLive)
        }

    @Test
    fun `F-51 without a live price only the converted side of a percentage has no number`() =
        ticketTest {
            start(boughtFor = 50_000)
            act { openTicket(Side.Sell) }
            act { chooseShare(Share.Max) }

            feed.drop()
            pass()

            assertEquals(TicketNumber.NoNumber, ticket.field)
            assertEquals(TicketNumber.Exact("0.00998003 BTC"), ticket.result)
        }

    // $500.00 at $60,000.00 is 0.00833333 BTC.
    @Test
    fun `SM-5 a new price changes the numbers and not the typed amount`() =
        ticketTest {
            start()
            typeNew(Side.Buy, "500")

            price(6_000_000)

            assertEquals(TicketNumber.Exact("500"), ticket.field)
            assertEquals(TicketNumber.About("0.00833333 BTC"), ticket.result)
            assertEquals("$60,000.00", ticket.market.price)
            assertEquals(PriceDirection.Up, ticket.market.direction)
        }

    // 0.19 BTC costs $9,704.26 at $51,075.05 and $11,400.00 at $60,000.00.
    @Test
    fun `SM-5 a new price checks the amount again`() =
        ticketTest {
            start()
            act { openTicket(Side.Buy) }
            act { switchUnit(AmountUnit.Btc) }
            act { typeAmount("0.19") }
            assertOn()

            price(6_000_000)
            assertOff(TicketProblem.NotEnough)
            price(PRICE)

            assertOn()
        }

    @Test
    fun `SM-5 a new balance shows at once and checks the amount again`() =
        ticketTest {
            start()
            typeNew(Side.Buy, "9800")
            assertOn()

            buy(50_000, PRICE)
            pass()

            assertEquals("$9,500.00", ticket.available)
            assertOff(TicketProblem.NotEnough)
        }

    @Test
    fun `F-97 a new region changes the text and not the amount`() =
        ticketTest {
            start()
            typeNew(Side.Buy, "500.5")
            val before = ticket.result

            act { changeRegion(germany) }

            // 50,050 x 100,000,000 / 5,107,505 = 979,930.5 satoshis.
            assertEquals(TicketNumber.About("0.00979930 BTC"), before)
            assertEquals(TicketNumber.About("0,00979930 BTC"), ticket.result)
            assertEquals(TicketNumber.Exact("500,5"), ticket.field)
            assertEquals("$10.000,00", ticket.available)
            act { typeAmount("500,55") }
            assertOn()
        }

    @Test
    fun `F-47 a closed ticket is gone and opens empty in USD`() =
        ticketTest {
            start()
            act { openTicket(Side.Buy) }
            val opened = ticket
            act { chooseShare(Share.Max) }
            act { switchUnit(AmountUnit.Btc) }

            act { closeTicket() }
            val closed = app.ticket.value
            price(PRICE)
            act { typeAmount("5") }
            val stillClosed = app.ticket.value
            act { openTicket(Side.Buy) }

            assertNull(closed)
            assertNull(stillClosed)
            assertEquals(opened, ticket)
        }

    @Test
    fun `SM-5 a live price without the saved data keeps the order off until it opens`() =
        ticketTest {
            feed.livePrice.enterForeground()
            pass()
            price(PRICE)

            typeNew(Side.Buy, "500")
            assertNull(ticket.available)
            assertFalse(ticket.areSharesOn)
            assertOff(problem = null)
            act { enterForeground() }

            assertEquals("$10,000.00", ticket.available)
            assertOn()
        }

    @Test
    fun `SM-5 the order never turns on while Home is still loading the saved data`() =
        ticketTest {
            feed.livePrice.enterForeground()
            pass()
            price(PRICE)
            typeNew(Side.Buy, "500")
            val homeWhenOn = homeWhenOrderIsOn()

            act { enterForeground() }

            assertOn()
            assertFalse(Portfolio.Loading in homeWhenOn)
        }

    @Test
    fun `F-94 no ticket opens when the saved data cannot open`() =
        ticketTest {
            phone.opensDatabase = false
            act { enterForeground() }

            act { openTicket(Side.Buy) }

            assertNull(app.ticket.value)
        }

    private fun ticketTest(body: suspend TicketApp.() -> Unit) =
        runTest {
            val app = TicketApp(this, TestPhone(folder))
            // `runTest` never ends while an app keeps retrying.
            try {
                app.body()
            } finally {
                app.act { close() }
            }
        }
}

/** The real app, live price and database on one thread with fake time. */
@OptIn(ExperimentalCoroutinesApi::class)
private class TicketApp(
    private val test: TestScope,
    val phone: TestPhone,
) {
    private val dispatcher = StandardTestDispatcher(test.testScheduler)
    private val ledger = testLedger(phone.also { it.dispatcher = dispatcher })
    val feed = PriceFeed(test.testScheduler.timeSource, dispatcher)
    val app = PaperTrader(ledger, feed.livePrice, phone.clock, unitedStates, dispatcher) {}
    val ticket: TicketState get() = assertNotNull(app.ticket.value)

    suspend fun start(
        boughtFor: Long? = null,
        boughtAt: Long = EARLIER_PRICE,
    ) {
        act { enterForeground() }
        if (boughtFor != null) buy(boughtFor, boughtAt)
        price(PRICE)
    }

    suspend fun buy(
        cents: Long,
        price: Long,
    ) {
        ledger.save(OrderRequest("one", Side.Buy, usd(cents), wholeBalance = false), Price(price))
    }

    // A screen changes at most 4 times a second.
    fun pass(time: Duration = 300.milliseconds) {
        test.advanceTimeBy(time)
        test.runCurrent()
    }

    fun act(action: PaperTrader.() -> Unit) {
        app.action()
        test.runCurrent()
    }

    fun homeWhenOrderIsOn(): List<Portfolio> {
        val seen = mutableListOf<Portfolio>()
        test.backgroundScope.launch(UnconfinedTestDispatcher(test.testScheduler)) {
            app.ticket.filterNotNull().filter { it.isOrderOn }.collect {
                seen += app.home.value.portfolio
            }
        }
        return seen
    }

    fun price(cents: Long) {
        feed.send(cents)
        pass()
    }

    fun typeNew(
        side: Side,
        text: String,
    ) {
        act { openTicket(side) }
        act { typeAmount(text) }
    }

    fun assertOn() {
        assertNull(ticket.problem)
        assertTrue(ticket.isOrderOn)
    }

    fun assertOff(problem: TicketProblem?) {
        assertEquals(problem, ticket.problem)
        assertFalse(ticket.isOrderOn)
    }
}
