package io.github.vaizakhter.papertrader.app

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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock
import kotlin.time.Instant

sealed interface SampleState {
    data object Loading : SampleState

    data object Failed : SampleState

    data class Opened(
        val times: Long,
    ) : SampleState
}

internal class PaperTrader(
    private val ledger: Ledger,
    private val livePrice: LivePrice,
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
    private var newestPrice: LastPrice? = null
    private var triedToSaveAt: Instant? = null
    private var isOpeningStarted = false
    private val mutableHome = MutableStateFlow(homeState())
    val home: StateFlow<HomeState> = mutableHome.asStateFlow()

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

    fun changeRegion(region: Region) {
        scope.launch {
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
        direction = directionAfter(shown, newest)
        val status = newest.status
        if (status !is PriceStatus.Busy) {
            retryAt = null
        } else if (status != shown.status) {
            retryAt = retryTime(clock.now(), status.left)
        }
        shown = newest
        update()
    }

    private fun directionAfter(
        before: ShownPrice,
        after: ShownPrice,
    ): PriceDirection? {
        val old = before.lastPrice?.cents
        val new = after.lastPrice?.cents
        return when {
            after.status != PriceStatus.Live -> null
            old == null || new == null || new == old -> direction
            new > old -> PriceDirection.Up
            else -> PriceDirection.Down
        }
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
        return HomeState(shownPortfolio, card)
    }
}
