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
import io.github.vaizakhter.papertrader.orders.OrderHistory
import io.github.vaizakhter.papertrader.orders.OrderState
import io.github.vaizakhter.papertrader.orders.Share
import io.github.vaizakhter.papertrader.orders.Ticket
import io.github.vaizakhter.papertrader.orders.TicketEvent
import io.github.vaizakhter.papertrader.orders.changeRegion
import io.github.vaizakhter.papertrader.orders.choose
import io.github.vaizakhter.papertrader.orders.event
import io.github.vaizakhter.papertrader.orders.paste
import io.github.vaizakhter.papertrader.orders.switchSide
import io.github.vaizakhter.papertrader.orders.switchUnit
import io.github.vaizakhter.papertrader.orders.timeUntilMidnight
import io.github.vaizakhter.papertrader.orders.type
import io.github.vaizakhter.papertrader.price.LivePrice
import io.github.vaizakhter.papertrader.price.PriceStatus
import io.github.vaizakhter.papertrader.price.ShownPrice
import io.github.vaizakhter.papertrader.storage.LastPrice
import io.github.vaizakhter.papertrader.storage.Ledger
import io.github.vaizakhter.papertrader.storage.OpenResult
import io.github.vaizakhter.papertrader.storage.OrderFilter
import io.github.vaizakhter.papertrader.storage.OrderPages
import io.github.vaizakhter.papertrader.storage.OrderRequest
import io.github.vaizakhter.papertrader.storage.Reason
import io.github.vaizakhter.papertrader.storage.SavedOrder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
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
    private val network: AutoCloseable = AutoCloseable {},
    private val pages: OrderPages = OrderPages { _, _ -> null },
    private val keepAwakeFor: (Job) -> Unit = {},
) {
    internal constructor(
        ledger: Ledger,
        livePrice: LivePrice,
        clock: Clock,
        region: Region,
        dispatcher: CoroutineDispatcher,
        keepAwake: (Job) -> Unit,
        connections: AutoCloseable,
    ) : this(ledger, livePrice, clock, region, dispatcher, connections, keepAwakeFor = keepAwake)

    private val scope = CoroutineScope(dispatcher.limitedParallelism(1))
    private val engine =
        OrderEngine(
            livePrice,
            ledger,
            ids = { Uuid.random().toString() },
            scope,
            stopsOnWrongBalance = isDebugBuild(),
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
    private val mutableOrder = MutableStateFlow<OrderStep?>(null)
    val order: StateFlow<OrderStep?> = mutableOrder.asStateFlow()
    private val mutableBanner = MutableStateFlow<OrderStep?>(null)
    val banner: StateFlow<OrderStep?> = mutableBanner.asStateFlow()
    private val mutableHistory =
        MutableStateFlow(OPENING_HISTORY)
    val history: StateFlow<HistoryScreen> = mutableHistory.asStateFlow()
    private val orderHistory = OrderHistory(pages, scope)
    private var isHistoryOpen = false
    private var midnight: Job? = null
    private var confirmedAt: Instant? = null
    private var sheetOpen = false
    private var lastOrderState: OrderState = OrderState.Empty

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
        scope.launch {
            engine.state.collect { state ->
                if (state is OrderState.Unknown && lastOrderState !is OrderState.Unknown) {
                    database = next(database, DatabaseEvent.ReadFailed)
                }
                lastOrderState = state
                confirmedAt = if (state is OrderState.Submitting) clock.now() else null
                update()
                scope.launch { addToHistory(state) }
            }
        }
        scope.launch { orderHistory.state.collect { updateHistory() } }
    }

    fun enterForeground() {
        scope.launch {
            if (!isHistoryOpen) return@launch
            watchMidnight()
            updateHistory()
        }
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

    fun openTicket(side: Side) {
        scope.launch {
            if (!engine.state.value.showsTicket()) {
                sheetOpen = true
                update()
                return@launch
            }
            if (database is DatabaseState.Failed) return@launch
            entered = emptyTicket(side)
            sheetOpen = true
            engine.handle(entered?.event(market()) ?: TicketEvent.InputCleared)
            update()
        }
    }

    fun closeTicket() {
        scope.launch {
            if (!engine.state.value.showsTicket()) return@launch
            entered = null
            sheetOpen = false
            engine.handle(TicketEvent.InputCleared)
            update()
        }
    }

    fun typeAmount(text: String) = changeTicket { it?.type(text, region) }

    fun pasteAmount(text: String) = changeTicket { it?.paste(text, region) }

    fun switchSide(side: Side) = changeTicket { it?.switchSide(side) }

    fun switchUnit(unit: AmountUnit) =
        changeTicket { ticket ->
            livePriceNow()?.let { ticket?.switchUnit(unit, it, region) } ?: ticket
        }

    fun chooseShare(share: Share) =
        changeTicket { ticket -> market()?.let { ticket?.choose(share, it.balances) } ?: ticket }

    fun review() {
        scope.launch {
            if (entered == null || engine.state.value !is OrderState.Ready) return@launch
            engine.review()
            sheetOpen = true
            update()
        }
    }

    fun confirm() {
        engine.confirm()
    }

    fun backToTicket() {
        scope.launch {
            val state = engine.state.value
            if (state is OrderState.Confirming || state is OrderState.ConfirmOff) {
                engine.handle(TicketEvent.Cancel)
                sheetOpen = true
                update()
                return@launch
            }
            if (state is OrderState.Rejected) {
                engine.handle(TicketEvent.Dismiss(keepsAmount = true, market = market()))
                sheetOpen = true
                update()
            }
        }
    }

    fun hide() {
        scope.launch {
            val state = engine.state.value
            if (state is OrderState.Submitting && sheetOpen) {
                sheetOpen = false
                update()
            }
            if (state is OrderState.Filled && sheetOpen && mutableOrder.value != null) {
                dismissResult()
            }
        }
    }

    fun closeOrder() {
        scope.launch {
            if (mutableOrder.value != null && engine.state.value.isResult()) dismissResult()
        }
    }

    fun openResult() {
        scope.launch {
            if (mutableBanner.value == null) return@launch
            sheetOpen = true
            update()
        }
    }

    fun bannerSeen() {
        scope.launch {
            if (mutableBanner.value != null) dismissResult()
        }
    }

    fun checkNow() {
        scope.launch {
            if (engine.state.value !is OrderState.Unknown) return@launch
            database = next(database, DatabaseEvent.Retry)
            portfolio = next(portfolio, PortfolioEvent.Reopening)
            update()
            val result = ledger.open()
            opened(result)
            if (result != OpenResult.Ready) return@launch
            val worked = engine.checkSaved()
            if (!worked) database = next(database, DatabaseEvent.ReadFailed)
            update()
        }
    }

    fun openHistory() {
        mutableHistory.value = OPENING_HISTORY
        scope.launch {
            isHistoryOpen = true
            orderHistory.open()
            watchMidnight()
            updateHistory()
        }
    }

    fun closeHistory() {
        scope.launch {
            isHistoryOpen = false
            midnight?.cancel()
        }
    }

    fun chooseFilter(filter: OrderFilter) = changeHistory { choose(filter) }

    fun rowsLeftBelow(count: Int) = changeHistory { rowsLeftBelow(count) }

    fun retryHistory() = changeHistory { retry() }

    private fun changeHistory(change: OrderHistory.() -> Unit) {
        scope.launch {
            if (!isHistoryOpen) return@launch
            orderHistory.change()
            updateHistory()
        }
    }

    private fun watchMidnight() {
        midnight?.cancel()
        midnight =
            scope.launch {
                while (true) {
                    delay(timeUntilMidnight(clock.now(), region))
                    updateHistory()
                }
            }
    }

    private suspend fun addToHistory(state: OrderState) {
        if (!isHistoryOpen) return
        if (state is OrderState.Filled) orderHistory.orderSaved(state.order)
        if (state is OrderState.Rejected) savedOrder(state.order.id)?.let(orderHistory::orderSaved)
        updateHistory()
    }

    // Each driver throws its own kind of exception (K-6).
    private suspend fun savedOrder(id: String): SavedOrder? =
        try {
            ledger.find(id)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            orderHistory.startOver()
            null
        }

    private fun updateHistory() {
        if (!isHistoryOpen) return
        val now = clock.now()
        mutableHistory.value =
            HistoryScreen(
                filter = orderHistory.filter.value,
                running = runningOrder(engine.state.value, confirmedAt ?: now, region),
                list = historyList(orderHistory.state.value, now, region),
            )
    }

    private fun dismissResult() {
        engine.handle(TicketEvent.Dismiss(keepsAmount = false, market = market()))
        entered = null
        sheetOpen = false
        update()
    }

    private fun changeTicket(change: (Ticket?) -> Ticket?) {
        scope.launch {
            if (!engine.state.value.showsTicket()) return@launch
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
            if (isHistoryOpen) watchMidnight()
            updateHistory()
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
            val result = open()
            opened(result)
            if (event == DatabaseEvent.ResetConfirmed &&
                result == OpenResult.Ready &&
                engine.state.value is OrderState.Unknown
            ) {
                dismissResult()
            }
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
        if (isHistoryOpen) orderHistory.startOver()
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
        engine.handle(market()?.let { TicketEvent.PriceFresh(it) } ?: TicketEvent.PriceStale)
        val state = engine.state.value
        mutableTicket.value =
            entered?.takeIf { state.showsTicket() }?.let {
                val card = home.value.card
                ticketState(it, state, card, livePriceNow(), balances(), region)
            }
        updateOrder(state)
    }

    private fun updateOrder(state: OrderState) {
        when (state) {
            is OrderState.Confirming -> {
                showConfirm(state.order, null, false, livePriceNow())
            }

            is OrderState.ConfirmOff -> {
                showConfirm(state.order, state.reason, false, livePriceNow())
            }

            is OrderState.Submitting -> {
                showConfirm(state.order, null, true, state.price)
            }

            is OrderState.Filled, is OrderState.Rejected, is OrderState.Unknown -> {
                showResult(state)
            }

            OrderState.Empty, is OrderState.Invalid, is OrderState.Blocked, is OrderState.Ready -> {
                mutableOrder.value = null
                mutableBanner.value = null
            }
        }
    }

    private fun showConfirm(
        order: OrderRequest,
        reason: Reason?,
        isPlacing: Boolean,
        price: Price?,
    ) {
        val card = home.value.card
        val shown =
            if (isPlacing && price != null) {
                card.copy(price = priceText(price, region), direction = null)
            } else {
                card
            }
        val stepBalances = if (isPlacing) engine.balancesAtConfirm else balances()
        mutableBanner.value = null
        mutableOrder.value =
            if (isPlacing && !sheetOpen) {
                null
            } else {
                confirmStep(
                    order,
                    reason,
                    isPlacing,
                    price,
                    market(),
                    stepBalances ?: balances(),
                    shown,
                    region,
                )
            }
    }

    private fun showResult(state: OrderState) {
        val result =
            resultStep(state, balances(), engine.priceAtConfirm, market(), region) ?: return
        mutableOrder.value = if (sheetOpen) result else null
        mutableBanner.value = if (sheetOpen) null else result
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
