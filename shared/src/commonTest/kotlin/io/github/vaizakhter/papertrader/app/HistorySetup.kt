package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.money.Amount
import io.github.vaizakhter.papertrader.money.AmountUnit
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Region
import io.github.vaizakhter.papertrader.money.Side
import io.github.vaizakhter.papertrader.orders.usd
import io.github.vaizakhter.papertrader.storage.OrderFilter
import io.github.vaizakhter.papertrader.storage.OrderPage
import io.github.vaizakhter.papertrader.storage.OrderPages
import io.github.vaizakhter.papertrader.storage.OrderRequest
import io.github.vaizakhter.papertrader.storage.Outcome
import io.github.vaizakhter.papertrader.storage.Reason
import io.github.vaizakhter.papertrader.storage.SavedOrder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

internal const val HISTORY_NOW = "2026-12-31T14:46:20Z"

/** Pages over the rows of the fake ledger, with a switch to fail and a switch to wait. */
internal class FakePages(
    private val ledger: FakeLedger,
) : OrderPages {
    private val waiting = mutableListOf<Continuation<Unit>>()
    var asked = 0
    var isFailing = false
    var isHeld = false

    override suspend fun page(
        filter: OrderFilter,
        before: Long?,
    ): OrderPage? {
        asked++
        val isOpen = ledger.wallet.value != null
        val page = if (isOpen && !isFailing) read(filter, before) else null
        // A wait that cannot be cancelled, so a late page really arrives (F-44).
        if (isHeld) suspendCoroutine { waiting += it }
        return page
    }

    // Source: F-33, F-40 and F-70.
    private fun read(
        filter: OrderFilter,
        before: Long?,
    ): OrderPage {
        val found =
            ledger.rows
                .filter { it.isIn(filter) && (before == null || it.number < before) }
                .sortedByDescending { it.number }
        return OrderPage(found.take(50), hasMore = found.size > 50, ledger.rows.isNotEmpty())
    }

    private fun SavedOrder.isIn(filter: OrderFilter): Boolean =
        when (filter) {
            OrderFilter.All -> true
            OrderFilter.Buys -> side == Side.Buy
            OrderFilter.Sells -> side == Side.Sell
            OrderFilter.NotFilled -> outcome is Outcome.NotFilled
        }

    fun releaseOldest() {
        check(waiting.isNotEmpty()) { "No page was asked for" }
        waiting.removeAt(0).resume(Unit)
    }

    fun releaseAll() {
        isHeld = false
        while (waiting.isNotEmpty()) releaseOldest()
    }
}

/** The real app with fake pages, and a clock that moves with the fake time. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class HistoryApp(
    val test: TestScope,
    usdCents: Long,
    btcSats: Long,
    region: Region,
) {
    private val dispatcher = StandardTestDispatcher(test.testScheduler)
    private var startOfTime = Instant.parse(HISTORY_NOW)
    private val elapsed: Duration get() = test.testScheduler.currentTime.milliseconds
    private val clock =
        object : Clock {
            override fun now(): Instant {
                // A timer that never ends would otherwise hang advanceUntilIdle.
                check(elapsed < 30.days) { "A timer is still running after 30 days" }
                return startOfTime + elapsed
            }
        }
    val ledger = FakeLedger(usdCents, btcSats, clock)
    val pages = FakePages(ledger)
    private val feed = StepPriceFeed(test.testScheduler.timeSource, dispatcher)
    val app =
        PaperTrader(ledger, feed.livePrice, clock, region, dispatcher, pages = pages) {}
    private var saved = 0

    val history: HistoryScreen get() = app.history.value
    val running: RunningOrder? get() = history.running
    val orders: HistoryList.Orders get() = assertIs<HistoryList.Orders>(history.list)
    val cards: List<OrderCard> get() = orders.cards
    val numbers: List<Long> get() = cards.map { it.number }
    val headings get() = cards.map { it.number to it.heading }

    /** Changes the clock without any time passing, like a phone that slept. */
    fun setClock(time: String) {
        startOfTime = Instant.parse(time) - elapsed
    }

    fun pass(time: Duration) {
        test.advanceTimeBy(time)
        test.runCurrent()
    }

    fun waitUntil(time: String) = pass(Instant.parse(time) - clock.now())

    fun act(action: PaperTrader.() -> Unit) {
        app.action()
        test.runCurrent()
    }

    fun price(cents: Long) {
        repeat(400) {
            test.runCurrent()
            if (feed.isOpen) {
                feed.send(cents)
                pass(300.milliseconds)
                return
            }
            pass(100.milliseconds)
        }
        error("The socket did not open")
    }

    /** Saves an order before the app starts. The first one is number 1. */
    suspend fun given(
        side: Side = Side.Buy,
        amount: Amount = usd(500),
        price: Long = STEP_PRICE,
        at: String = HISTORY_NOW,
        reason: Reason? = null,
    ) {
        setClock(at)
        ledger.forceReason = reason
        ledger.save(OrderRequest("given-${++saved}", side, amount, false), Price(price))
        ledger.forceReason = null
    }

    suspend fun givenBuys(count: Int) = repeat(count) { given() }

    fun openConfirm(
        side: Side = Side.Buy,
        text: String = "500",
        unit: AmountUnit = AmountUnit.Usd,
    ) {
        act { openTicket(side) }
        if (unit == AmountUnit.Btc) act { switchUnit(unit) }
        act { typeAmount(text) }
        act { review() }
        assertIs<OrderStep.Confirm>(app.order.value)
    }

    fun trade(
        side: Side = Side.Buy,
        text: String = "500",
    ) {
        openConfirm(side, text)
        act { confirm() }
    }

    fun holdSave(): CompletableDeferred<Unit> {
        val gate = CompletableDeferred<Unit>()
        ledger.beforeSave = { gate.await() }
        return gate
    }

    fun finish(gate: CompletableDeferred<Unit>) {
        gate.complete(Unit)
        test.runCurrent()
    }

    fun releaseOldestPage() {
        pages.releaseOldest()
        test.runCurrent()
    }

    fun releaseAllPages() {
        pages.releaseAll()
        test.runCurrent()
    }
}

internal fun historyTest(
    now: String = HISTORY_NOW,
    usdCents: Long = 1_000_000,
    btcSats: Long = 0,
    region: Region = STEP_REGION,
    seed: suspend HistoryApp.() -> Unit = {},
    body: suspend HistoryApp.() -> Unit,
) = runTest {
    val history = HistoryApp(this, usdCents, btcSats, region)
    try {
        history.ledger.open()
        history.seed()
        history.setClock(now)
        history.act { enterForeground() }
        history.price(STEP_PRICE)
        history.body()
    } finally {
        history.app.close()
        testScheduler.runCurrent()
    }
}

internal fun HistoryApp.assertNumbers(numbers: Iterable<Long>) =
    assertEquals(numbers.toList(), this.numbers)
