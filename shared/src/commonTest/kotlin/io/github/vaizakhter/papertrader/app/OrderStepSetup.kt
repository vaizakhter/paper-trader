package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.money.AmountUnit
import io.github.vaizakhter.papertrader.money.Balances
import io.github.vaizakhter.papertrader.money.Cents
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Region
import io.github.vaizakhter.papertrader.money.Satoshis
import io.github.vaizakhter.papertrader.money.Side
import io.github.vaizakhter.papertrader.storage.LastPrice
import io.github.vaizakhter.papertrader.storage.Ledger
import io.github.vaizakhter.papertrader.storage.OpenResult
import io.github.vaizakhter.papertrader.storage.OrderRequest
import io.github.vaizakhter.papertrader.storage.Outcome
import io.github.vaizakhter.papertrader.storage.Reason
import io.github.vaizakhter.papertrader.storage.SaveResult
import io.github.vaizakhter.papertrader.storage.SavedOrder
import io.github.vaizakhter.papertrader.storage.Wallet
import io.github.vaizakhter.papertrader.storage.decideOrder
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.AbstractLongTimeSource
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.DurationUnit
import kotlin.time.Instant
import kotlin.time.TimeSource

// The examples of the specs: US separators and a 24-hour clock, in UTC.
internal val STEP_REGION = Region('.', ',', 3, 3, clock24 = true, offsetAt = { 0.hours })
internal val STEP_START = Instant.parse("2026-12-31T14:32:08Z")

// The price of "Worked money examples".
internal const val STEP_PRICE = 5_107_505L

internal class StepTimeSource : AbstractLongTimeSource(DurationUnit.MILLISECONDS) {
    private var nowMillis = 0L

    override fun read(): Long = nowMillis

    fun advance(duration: Duration) {
        nowMillis += duration.inWholeMilliseconds
    }
}

internal enum class SaveMode {
    Normal,
    RefusedNotSaved,
    UnknownNotSaved,
    UnknownSaved,
}

internal data class LedgerSnapshot(
    val rows: List<SavedOrder>,
    val saveIds: List<String>,
    val storedUsd: Long,
    val storedBtc: Long,
)

/** The ledger on one thread, with a switch for each save and read failure. */
internal class FakeLedger(
    usdCents: Long,
    btcSats: Long,
    private val clock: Clock,
) : Ledger {
    private val mutex = Mutex()
    private var storedUsd = usdCents
    private var storedBtc = btcSats
    private var storedLastPrice: LastPrice? = null
    private var number = 0L
    private var isOpen = false
    private val byId = mutableMapOf<String, SavedOrder>()
    val rows = mutableListOf<SavedOrder>()
    val saveIds = mutableListOf<String>()
    val findIds = mutableListOf<String>()
    var openCalls = 0
    var freshCalls = 0
    var nextOpen: OpenResult = OpenResult.Ready
    var nextFresh: OpenResult = OpenResult.Ready
    var saveMode: (OrderRequest) -> SaveMode = { SaveMode.Normal }
    var forceReason: Reason? = null
    var findFailure: Throwable? = null
    var beforeSave: suspend () -> Unit = {}
    var beforeFind: suspend () -> Unit = {}
    var beforeOpen: suspend () -> Unit = {}
    private val mutableWallet = MutableStateFlow<Wallet?>(null)
    override val wallet: StateFlow<Wallet?> = mutableWallet.asStateFlow()

    fun storedBalances() = Cents(storedUsd) to Satoshis(storedBtc)

    suspend fun snapshot(): LedgerSnapshot =
        mutex.withLock {
            LedgerSnapshot(rows.toList(), saveIds.toList(), storedUsd, storedBtc)
        }

    override suspend fun open(): OpenResult {
        beforeOpen()
        return mutex.withLock {
            openCalls++
            if (nextOpen == OpenResult.Ready) {
                isOpen = true
                showWallet()
            } else {
                isOpen = false
                mutableWallet.value = null
            }
            nextOpen
        }
    }

    override suspend fun startFresh(): OpenResult {
        beforeOpen()
        return mutex.withLock {
            freshCalls++
            if (nextFresh == OpenResult.Ready) {
                storedUsd = 1_000_000
                storedBtc = 0
                storedLastPrice = null
                number = 0
                rows.clear()
                byId.clear()
                isOpen = true
                showWallet()
            } else {
                isOpen = false
                mutableWallet.value = null
            }
            nextFresh
        }
    }

    override suspend fun save(
        order: OrderRequest,
        price: Price?,
    ): SaveResult {
        mutex.withLock { saveIds += order.id }
        beforeSave()
        return mutex.withLock { saveLocked(order, price) }
    }

    private fun saveLocked(
        order: OrderRequest,
        price: Price?,
    ): SaveResult {
        if (!isOpen) return SaveResult.Unknown
        byId[order.id]?.let { return resultOf(it) }
        val mode = saveMode(order)
        when (mode) {
            SaveMode.RefusedNotSaved -> return SaveResult.NotFilled(Reason.SaveFailed)

            SaveMode.UnknownNotSaved -> return SaveResult.Unknown

            SaveMode.Normal,
            SaveMode.UnknownSaved,
            -> Unit
        }
        val outcome =
            forceReason?.let { Outcome.NotFilled(it) }
                ?: decideOrder(order, price, Balances(Cents(storedUsd), Satoshis(storedBtc)))
        val saved =
            SavedOrder(
                number = ++number,
                id = order.id,
                side = order.side,
                asked = order.amount,
                at = clock.now(),
                outcome = outcome,
            )
        rows += saved
        byId[order.id] = saved
        if (outcome is Outcome.Filled) {
            storedUsd = outcome.usdAfter.value
            storedBtc = outcome.btcAfter.value
            storedLastPrice = LastPrice(outcome.price, clock.now())
        }
        if (mode == SaveMode.UnknownSaved) return SaveResult.Unknown
        showWallet()
        return resultOf(saved)
    }

    private fun resultOf(saved: SavedOrder): SaveResult =
        when (val outcome = saved.outcome) {
            is Outcome.Filled -> SaveResult.Filled(saved)
            is Outcome.NotFilled -> SaveResult.NotFilled(outcome.reason)
        }

    override suspend fun find(id: String): SavedOrder? {
        mutex.withLock { findIds += id }
        beforeFind()
        findFailure?.let { throw it }
        return mutex.withLock {
            check(isOpen) { "The database is not open" }
            byId[id]
        }
    }

    override suspend fun saveLastPrice(last: LastPrice): Boolean =
        mutex.withLock {
            if (!isOpen) return@withLock false
            storedLastPrice = last
            showWallet()
            true
        }

    override fun close(): Job = Job()

    private fun showWallet() {
        mutableWallet.value =
            Wallet(Cents(storedUsd), Satoshis(storedBtc), storedLastPrice)
    }
}

/** The real app, engine, live price and fake ledger on one thread with fake time. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class OrderApp(
    val test: TestScope,
    usdCents: Long = 1_000_000,
    btcSats: Long = 0,
    timeSource: TimeSource.WithComparableMarks? = null,
) {
    val dispatcher = StandardTestDispatcher(test.testScheduler)
    val clock =
        object : Clock {
            override fun now(): Instant = STEP_START
        }
    val ledger = FakeLedger(usdCents, btcSats, clock)
    val feed = StepPriceFeed(timeSource ?: test.testScheduler.timeSource, dispatcher)
    val app = PaperTrader(ledger, feed.livePrice, clock, STEP_REGION, dispatcher) {}

    val order: OrderStep? get() = app.order.value
    val banner: OrderStep? get() = app.banner.value
    val ticket: TicketState? get() = app.ticket.value
    val home: HomeState get() = app.home.value
    val portfolio: Portfolio get() = home.portfolio

    fun pass(time: Duration = 300.milliseconds) {
        test.advanceTimeBy(time)
        test.runCurrent()
    }

    fun act(action: PaperTrader.() -> Unit) {
        app.action()
        test.runCurrent()
    }

    fun awaitOpen() {
        repeat(400) {
            test.runCurrent()
            if (feed.isOpen) return
            test.advanceTimeBy(100.milliseconds)
        }
        error("The socket did not open")
    }

    fun start(price: Long = STEP_PRICE) {
        act { enterForeground() }
        awaitOpen()
        price(price)
    }

    fun price(cents: Long) {
        if (!feed.isOpen) awaitOpen()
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

    fun openConfirm(
        side: Side,
        text: String,
        unit: AmountUnit = AmountUnit.Usd,
    ) {
        act { openTicket(side) }
        if (unit == AmountUnit.Btc) act { switchUnit(unit) }
        act { typeAmount(text) }
        act { review() }
    }

    fun confirm() {
        act { confirm() }
    }

    fun priceThenConfirm(cents: Long) {
        feed.send(cents)
        app.confirm()
        test.runCurrent()
        pass()
    }

    fun close() {
        app.close()
        test.runCurrent()
    }
}

internal fun orderTest(
    usdCents: Long = 1_000_000,
    btcSats: Long = 0,
    timeSource: TimeSource.WithComparableMarks? = null,
    body: suspend OrderApp.() -> Unit,
) = runTest {
    val app = OrderApp(this, usdCents, btcSats, timeSource)
    try {
        app.start()
        app.body()
    } finally {
        app.close()
    }
}

internal fun OrderApp.isOrderStepConfirm(): OrderStep.Confirm = assertIs<OrderStep.Confirm>(order)

internal fun OrderApp.isFailed(): OrderStep.Failed = assertIs<OrderStep.Failed>(order)

internal fun OrderApp.isFilled(): OrderStep.Filled = assertIs<OrderStep.Filled>(order)

internal fun OrderApp.assertNoResultBothWays() {
    assertTrue(order == null || banner == null, "Order and banner were both set")
}
