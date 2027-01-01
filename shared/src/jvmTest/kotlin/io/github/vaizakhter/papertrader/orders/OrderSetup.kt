package io.github.vaizakhter.papertrader.orders

import io.github.vaizakhter.papertrader.money.Amount
import io.github.vaizakhter.papertrader.money.Balances
import io.github.vaizakhter.papertrader.money.Cents
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Side
import io.github.vaizakhter.papertrader.storage.OpenResult
import io.github.vaizakhter.papertrader.storage.OrderRow
import io.github.vaizakhter.papertrader.storage.Step
import io.github.vaizakhter.papertrader.storage.TestPhone
import io.github.vaizakhter.papertrader.storage.Trader
import io.github.vaizakhter.papertrader.storage.Wallet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import java.sql.SQLException
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

// $51,075.05, at which $500.00 buys 0.00978951 BTC (B-4).
internal const val PRICE = 5_107_505L
internal val buy500 = OrderInput(Side.Buy, Amount.Usd(Cents(50_000)), wholeBalance = false)

/** The real engine, live price and database on one thread with fake time. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class OrderSetup(
    phone: TestPhone,
    stopsOnWrongBalance: Boolean = true,
) {
    val time = TestCoroutineScheduler()
    private val dispatcher = StandardTestDispatcher(time)
    val trader = Trader(phone.also { it.dispatcher = dispatcher })
    val ledger = WatchedLedger(trader.ledger)
    val feed = PriceFeed(time.timeSource, dispatcher)
    val app = CoroutineScope(dispatcher + Job())
    private var keys = 0
    val engine =
        OrderEngine(
            feed.livePrice,
            ledger,
            { "key-${++keys}" },
            app,
            stopsOnWrongBalance,
        )

    val state: OrderState get() = engine.state.value
    val wallet: Wallet get() = checkNotNull(ledger.wallet.value)
    val rows: List<OrderRow> get() = trader.rows
    val now: Duration get() = time.currentTime.milliseconds

    init {
        assertEquals(OpenResult.Ready, wait { ledger.open() })
        feed.livePrice.enterForeground()
        time.runCurrent()
    }

    fun <T> start(action: suspend () -> T) = CoroutineScope(dispatcher).async { action() }

    fun <T> wait(action: suspend () -> T): T {
        val result = start(action)
        time.runCurrent()
        assertTrue(result.isCompleted, "It waits for something")
        return result.getCompleted()
    }

    fun pass(duration: Duration) {
        time.advanceTimeBy(duration)
        time.runCurrent()
    }

    fun price(cents: Long) {
        feed.send(cents)
        time.runCurrent()
    }

    fun market(cents: Long) = Market(Price(cents), Balances(wallet.usd, wallet.btc))

    fun openPopup(
        input: OrderInput = buy500,
        cents: Long = PRICE,
    ) {
        price(cents)
        engine.handle(TicketEvent.InputValid(input, market(cents)))
        engine.review()
    }

    fun confirm() {
        engine.confirm()
        time.runCurrent()
    }

    /** Every step from the first one that `fails` on, until the next call. */
    fun failFrom(fails: (Step) -> Boolean) {
        var failed = false
        trader.files.onStep = { step ->
            failed = failed || fails(step)
            if (failed) throw SQLException("The database fails in this test")
        }
    }

    fun failOnce(fails: (Step) -> Boolean) {
        var failed = false
        trader.files.onStep = { step ->
            if (!failed && fails(step)) {
                failed = true
                throw SQLException("The database fails in this test")
            }
        }
    }

    fun repair() {
        trader.files.onStep = {}
    }
}
