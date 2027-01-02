package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.chart.ChartData
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Region
import io.github.vaizakhter.papertrader.money.priceText
import io.github.vaizakhter.papertrader.money.timeText
import io.github.vaizakhter.papertrader.price.LivePrice
import io.github.vaizakhter.papertrader.price.PriceStatus
import io.github.vaizakhter.papertrader.price.ShownPrice
import io.github.vaizakhter.papertrader.storage.LastPrice
import io.github.vaizakhter.papertrader.storage.Ledger
import io.github.vaizakhter.papertrader.storage.OpenResult
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

private val TIME_BETWEEN_REDRAWS = 250.milliseconds

class PaperTrader internal constructor(
    private val ledger: Ledger,
    private val livePrice: LivePrice,
    private val chart: ChartData,
    private val clock: Clock,
    private var region: Region,
    dispatcher: CoroutineDispatcher,
    private val keepAwakeFor: (Job) -> Unit = {},
    private val network: AutoCloseable,
) {
    private val scope = CoroutineScope(dispatcher.limitedParallelism(1))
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
    private var isOpened = false
    private var isInForeground = false
    private val mutableHome = MutableStateFlow(homeState())
    val home: StateFlow<HomeState> = mutableHome.asStateFlow()
    private val mutableCandles = MutableStateFlow<HomeCandles>(HomeCandles.Loading)
    val homeCandles: StateFlow<HomeCandles> = mutableCandles.asStateFlow()
    private val priceLine = MutableStateFlow(newestKnownPrice() to region)
    private val mutableBigChart = MutableStateFlow<BigChart>(BigChart.Loading)
    val bigChart: StateFlow<BigChart> = mutableBigChart.asStateFlow()

    init {
        scope.launch { livePrice.shown.collect(::take) }
        scope.launch {
            combine(chart.state, chart.candles, ::homeCandles).conflate().collect {
                mutableCandles.value = it
                delay(TIME_BETWEEN_REDRAWS)
            }
        }
        scope.launch {
            combine(chart.state, chart.candles, chart.updatedAt, priceLine) {
                state,
                candles,
                updatedAt,
                (live, region),
                ->
                bigChart(state, candles, updatedAt, live, region)
            }.conflate().collect {
                mutableBigChart.value = it
                delay(TIME_BETWEEN_REDRAWS)
            }
        }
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
            isInForeground = true
            oneMoveAtATime.withLock { livePrice.enterForeground() }
            showChart()
            if (isOpeningStarted) return@launch
            isOpeningStarted = true
            opened(ledger.open())
            isOpened = true
            showChart()
        }
    }

    fun enterBackground() {
        val leaving =
            scope.launch {
                isInForeground = false
                chart.hide()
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
            chart.changeInterval(tab.interval)
            update()
        }
    }

    fun retryChart() = chart.retry()

    internal fun changeRegion(region: Region) {
        scope.launch {
            this@PaperTrader.region = region
            update()
        }
    }

    fun close(): Job {
        chart.hide()
        livePrice.enterBackground()
        scope.cancel()
        network.close()
        return ledger.close()
    }

    // The saved candles can only be read once the database is open (C-4).
    private fun showChart() {
        if (isOpened && isInForeground) chart.show()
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
            if (database != DatabaseState.Ready) return@launch
            // The chart started without its saved candles (C-4).
            chart.hide()
            showChart()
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
            val isFresh = shown.status == PriceStatus.Live && shown.lastPrice != null
            val hasPrice = shown.lastPrice != null || wallet.lastPrice != null
            portfolio = next(portfolio, PortfolioEvent.WalletLoaded(isFresh, hasPrice))
            val price = if (isFresh) PortfolioEvent.PriceFresh else PortfolioEvent.PriceStale
            portfolio = next(portfolio, price)
        }
        mutableHome.value = homeState()
        priceLine.value = newestKnownPrice() to region
    }

    private fun newestKnownPrice(): Price? =
        shown.lastPrice ?: (newestPrice ?: ledger.wallet.value?.lastPrice)?.price

    private fun homeState(): HomeState {
        val wallet = ledger.wallet.value
        val known = newestPrice ?: wallet?.lastPrice
        val price = newestKnownPrice()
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
