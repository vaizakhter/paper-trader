package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.money.AmountUnit
import io.github.vaizakhter.papertrader.money.Balances
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Region
import io.github.vaizakhter.papertrader.money.Side
import io.github.vaizakhter.papertrader.money.priceText
import io.github.vaizakhter.papertrader.money.timeText
import io.github.vaizakhter.papertrader.orders.Market
import io.github.vaizakhter.papertrader.orders.OrderEngine
import io.github.vaizakhter.papertrader.orders.Share
import io.github.vaizakhter.papertrader.orders.Ticket
import io.github.vaizakhter.papertrader.orders.TicketEvent
import io.github.vaizakhter.papertrader.orders.changeRegion
import io.github.vaizakhter.papertrader.orders.choose
import io.github.vaizakhter.papertrader.orders.event
import io.github.vaizakhter.papertrader.orders.paste
import io.github.vaizakhter.papertrader.orders.switchSide
import io.github.vaizakhter.papertrader.orders.switchUnit
import io.github.vaizakhter.papertrader.orders.type
import io.github.vaizakhter.papertrader.price.LivePrice
import io.github.vaizakhter.papertrader.price.PriceStatus
import io.github.vaizakhter.papertrader.price.ShownPrice
import io.github.vaizakhter.papertrader.storage.LastPrice
import io.github.vaizakhter.papertrader.storage.Ledger
import io.github.vaizakhter.papertrader.storage.OpenResult
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid
import io.github.vaizakhter.papertrader.orders.openTicket as emptyTicket

class PaperTrader internal constructor(
    private val ledger: Ledger,
    private val livePrice: LivePrice,
    private val clock: Clock,
    private var region: Region,
    dispatcher: CoroutineDispatcher,
    private val keepAwakeFor: (Job) -> Unit = {},
    private val network: AutoCloseable,
) {
    private val scope = CoroutineScope(dispatcher.limitedParallelism(1))
    private val engine =
        OrderEngine(
            livePrice,
            ledger,
            ids = { Uuid.random().toString() },
            scope,
            stopsOnWrongBalance = false,
        )
    private val oneMoveAtATime = Mutex()
    private var database: DatabaseState = DatabaseState.Opening
    private var portfolio = PortfolioState.Loading
    private var shown = livePrice.shown.value
    private var direction: PriceDirection? = null
    private var retryAt: Instant? = null
    private var tab = START_TAB
    private var newestPrice: LastPrice? = null
    private var triedToSaveAt: Instant? = null
    private var isOpeningStarted = false
    private val mutableHome = MutableStateFlow(homeState())
    val home: StateFlow<HomeState> = mutableHome.asStateFlow()
    private var entered: Ticket? = null
    private val mutableTicket = MutableStateFlow<TicketState?>(null)
    val ticket: StateFlow<TicketState?> = mutableTicket.asStateFlow()

    init {
        scope.launch { livePrice.shown.collect(::take) }
        scope.launch {
            ledger.wallet.collect {
                portfolio = next(portfolio, PortfolioEvent.WalletChanged)
                update()
            }
        }
        scope.launch {
            livePrice.arrivals.filterNotNull().collect {
                newestPrice = LastPrice(it.price, clock.now())
                if (lastPriceIsDue(clock.now(), triedToSaveAt)) save()
            }
        }
    }

    fun enterForeground() {
        scope.launch {
            oneMoveAtATime.withLock { livePrice.enterForeground() }
            if (isOpeningStarted) return@launch
            isOpeningStarted = true
            opened(ledger.open())
        }
    }

    fun enterBackground() {
        val leaving =
            scope.launch {
                oneMoveAtATime.withLock {
                    save()
                    livePrice.enterBackground()
                }
            }
        keepAwakeFor(leaving)
    }

    fun tryAgain() {
        reopen(DatabaseEvent.Retry, ledger::open)
    }

    fun startFresh() {
        reopen(DatabaseEvent.ResetConfirmed, ledger::startFresh)
    }

    fun chooseTab(tab: TimeTab) {
        scope.launch {
            this@PaperTrader.tab = tab
            update()
        }
    }

    // The screen asks this after an edit: a refused letter changes nothing, so the flow is silent.
    suspend fun ticketNow(): TicketState? = scope.async { mutableTicket.value }.await()

    fun openTicket(side: Side) =
        changeTicket { if (database is DatabaseState.Failed) it else emptyTicket(side) }

    fun closeTicket() = changeTicket { null }

    fun typeAmount(text: String) = changeTicket { it?.type(text, region) }

    fun pasteAmount(text: String) = changeTicket { it?.paste(text, region) }

    fun switchSide(side: Side) = changeTicket { it?.switchSide(side) }

    fun switchUnit(unit: AmountUnit) =
        changeTicket { ticket ->
            livePriceNow()?.let { ticket?.switchUnit(unit, it, region) } ?: ticket
        }

    fun chooseShare(share: Share) =
        changeTicket { ticket -> market()?.let { ticket?.choose(share, it.balances) } ?: ticket }

    private fun changeTicket(change: (Ticket?) -> Ticket?) {
        scope.launch {
            val changed = change(entered)
            entered = changed
            engine.handle(changed?.event(market()) ?: TicketEvent.InputCleared)
            update()
        }
    }

    internal fun changeRegion(region: Region) {
        scope.launch {
            entered = entered?.changeRegion(this@PaperTrader.region, region)
            this@PaperTrader.region = region
            update()
        }
    }

    fun close(): Job {
        livePrice.enterBackground()
        scope.cancel()
        network.close()
        return ledger.close()
    }

    private fun reopen(
        event: DatabaseEvent,
        open: suspend () -> OpenResult,
    ) {
        scope.launch {
            // A second tap finds the database opening already, and does nothing.
            if (database !is DatabaseState.Failed) return@launch
            database = next(database, event)
            portfolio = next(portfolio, PortfolioEvent.Reopening)
            update()
            opened(open())
        }
    }

    private fun opened(result: OpenResult) {
        val event =
            when (result) {
                OpenResult.Ready -> DatabaseEvent.OpenOK
                OpenResult.CannotOpen -> DatabaseEvent.OpenFailed(DataProblem.CannotOpen)
                OpenResult.DoesNotMatch -> DatabaseEvent.OpenFailed(DataProblem.DoesNotMatch)
            }
        database = next(database, event)
        update()
    }

    // A failed save also counts as a try, so the next one is 5 s later (F-25).
    private suspend fun save() {
        val price = newestPrice ?: return
        if (database != DatabaseState.Ready) return
        triedToSaveAt = clock.now()
        ledger.saveLastPrice(price)
    }

    private fun take(newest: ShownPrice) {
        direction = directionAfter(direction, shown, newest)
        val status = newest.status
        if (status !is PriceStatus.Busy) {
            retryAt = null
        } else if (status != shown.status) {
            retryAt = retryTime(clock.now(), status.left)
        }
        shown = newest
        update()
    }

    private fun update() {
        val wallet = ledger.wallet.value
        if (database == DatabaseState.Ready && wallet != null) {
            val isFresh = livePriceNow() != null
            val hasPrice = shown.lastPrice != null || wallet.lastPrice != null
            portfolio = next(portfolio, PortfolioEvent.WalletLoaded(isFresh, hasPrice))
            val price = if (isFresh) PortfolioEvent.PriceFresh else PortfolioEvent.PriceStale
            portfolio = next(portfolio, price)
        }
        mutableHome.value = homeState()
        updateTicket()
    }

    private fun updateTicket() {
        engine.handle(market()?.let { TicketEvent.PriceFresh(it) } ?: TicketEvent.PriceStale)
        mutableTicket.value =
            entered?.let {
                val card = home.value.card
                ticketState(it, engine.state.value, card, livePriceNow(), balances(), region)
            }
    }

    private fun livePriceNow(): Price? = shown.lastPrice.takeIf { shown.status == PriceStatus.Live }

    private fun balances(): Balances? = ledger.wallet.value?.let { Balances(it.usd, it.btc) }

    private fun market(): Market? {
        val price = livePriceNow()
        val balances = balances()
        if (database != DatabaseState.Ready || price == null || balances == null) return null
        return Market(price, balances)
    }

    private fun homeState(): HomeState {
        val wallet = ledger.wallet.value
        val known = newestPrice ?: wallet?.lastPrice
        val price = shown.lastPrice ?: known?.price
        val shownPortfolio =
            when (val current = database) {
                DatabaseState.Opening -> {
                    Portfolio.Loading
                }

                DatabaseState.Ready -> {
                    if (wallet == null || portfolio == PortfolioState.Loading) {
                        Portfolio.Loading
                    } else {
                        readyPortfolio(portfolio, wallet, known, price, region)
                    }
                }

                is DatabaseState.Failed -> {
                    Portfolio.Failed(current.problem)
                }
            }
        val card =
            PriceCard(
                price = price?.let { priceText(it, region) },
                direction = direction,
                status = shown.status,
                retryTime = retryAt?.let { timeText(it, region) },
            )
        val chart = chartArea(tab, shown.status)
        return HomeState(shownPortfolio, card, chart, startingBalanceText(region))
    }
}
