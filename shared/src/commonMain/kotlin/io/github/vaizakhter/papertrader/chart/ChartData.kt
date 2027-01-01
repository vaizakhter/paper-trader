package io.github.vaizakhter.papertrader.chart

import io.github.vaizakhter.papertrader.price.CandleEvent
import io.github.vaizakhter.papertrader.price.CandleUpdate
import io.github.vaizakhter.papertrader.price.FAILURES_TO_SWITCH_HOST
import io.github.vaizakhter.papertrader.price.LiveHost
import io.github.vaizakhter.papertrader.price.LivePrice
import io.github.vaizakhter.papertrader.price.Network
import io.github.vaizakhter.papertrader.price.START_INTERVAL
import io.github.vaizakhter.papertrader.price.askedToWait
import io.github.vaizakhter.papertrader.price.waitAfter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private val CANDLE_FETCH_TIMEOUT = 10.seconds

class ChartData(
    private val source: CandleSource,
    private val store: CandleStore,
    private val price: LivePrice,
    private val network: Network,
    dispatcher: CoroutineDispatcher,
    private val clock: Clock,
    private val random: Random,
    private val symbol: String,
) {
    private val queue = dispatcher.limitedParallelism(1)
    private val scope = CoroutineScope(queue)
    private val shownState = MutableStateFlow<ChartState>(ChartState.Hidden)
    private val shownCandles = MutableStateFlow<List<CandleUpdate>>(emptyList())
    private val shownUpdatedAt = MutableStateFlow<Instant?>(null)

    private var currentInterval = START_INTERVAL
    private var loadedInterval: String? = null

    // The state stays Hidden while the saved candles are read.
    private var isOpen = false
    private var readNumber = 0
    private var fetchNumber = 0
    private var fetchJob: Job? = null
    private var retryJob: Job? = null
    private var failures = 0
    private var failuresOfHost = 0
    private var onBackup = price.host.value.onBackup
    private var hostSwitchesSeen = price.host.value.switches

    val state: StateFlow<ChartState> = shownState.asStateFlow()

    val candles: StateFlow<List<CandleUpdate>> = shownCandles.asStateFlow()

    val updatedAt: StateFlow<Instant?> = shownUpdatedAt.asStateFlow()

    init {
        scope.launch {
            price.host.collect { host -> if (host.switches != hostSwitchesSeen) joinHost(host) }
        }
        scope.launch {
            price.candles.collect { event ->
                when (event) {
                    is CandleEvent.Update -> Unit
                    CandleEvent.Reload -> fetchAfter(ChartEvent.GapFound)
                }
            }
        }
        scope.launch {
            network.online.collect { online -> if (online) networkReturned() else networkLost() }
        }
    }

    fun show() {
        scope.launch {
            if (isOpen) return@launch
            isOpen = true
            showSavedAndFetch()
        }
    }

    fun hide() {
        scope.launch {
            isOpen = false
            readNumber++
            stopFetch()
            move(ChartEvent.Hide)
        }
    }

    fun changeInterval(interval: String) {
        scope.launch {
            if (interval == currentInterval) return@launch
            currentInterval = interval
            price.changeInterval(interval)
            stopFetch()
            move(ChartEvent.IntervalChanged(saved = false))
            showCandles(interval, fetched = null)
            if (isOpen) showSavedAndFetch()
        }
    }

    fun retry() {
        scope.launch { fetchAfter(ChartEvent.Retry) }
    }

    private fun isLoading() =
        shownState.value == ChartState.Loading || shownState.value == ChartState.Refreshing

    private suspend fun showSavedAndFetch() {
        val number = ++readNumber
        val interval = currentInterval
        if (loadedInterval != interval) {
            val saved = readSaved(interval)
            if (number != readNumber) return
            // A fetch can end during the read, and its candles are newer.
            if (loadedInterval != interval) showCandles(interval, saved)
        }
        val hasCandles = loadedInterval == interval
        val isHidden = shownState.value == ChartState.Hidden
        move(if (isHidden) ChartEvent.Shown(hasCandles) else ChartEvent.IntervalChanged(hasCandles))
        startFetch()
    }

    private fun showCandles(
        interval: String,
        fetched: SavedCandles?,
    ) {
        shownCandles.value = fetched?.candles.orEmpty()
        shownUpdatedAt.value = fetched?.fetchedAt
        loadedInterval = interval.takeIf { fetched != null }
    }

    private suspend fun readSaved(interval: String): SavedCandles? =
        try {
            store.read(interval)?.takeIf { it.candles.isNotEmpty() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }

    private fun move(event: ChartEvent) {
        shownState.value = nextChart(shownState.value, event)
    }

    private fun fetchAfter(event: ChartEvent) {
        val before = shownState.value
        move(event)
        if (shownState.value != before) startFetch()
    }

    private fun startFetch() {
        stopFetch()
        val number = fetchNumber
        fetchJob = scope.launch { fetch(number, currentInterval) }
    }

    private fun stopFetch() {
        fetchNumber++
        fetchJob?.cancel()
        retryJob?.cancel()
    }

    private suspend fun fetch(
        number: Int,
        interval: String,
    ) {
        waitForBinance()
        val address = klinesAddress(symbol, interval, onBackup)
        val reply =
            try {
                withTimeoutOrNull(CANDLE_FETCH_TIMEOUT) { source.get(address) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        if (number != fetchNumber) return
        when (reply) {
            is CandleReply.Ok -> {
                val candles = readKlines(reply.text, interval)
                if (candles == null) fetchFailed() else fetchSucceeded(interval, candles)
            }

            is CandleReply.Refused -> {
                val asked = askedToWait(reply.status, reply.retryAfter)
                if (asked == null) fetchFailed() else askedToWaitFor(asked)
            }

            CandleReply.Failed, null -> {
                fetchFailed()
            }
        }
    }

    private suspend fun waitForBinance() {
        while (true) delay(price.waitLeft().takeIf { it.isPositive() } ?: return)
    }

    private suspend fun fetchSucceeded(
        interval: String,
        candles: List<CandleUpdate>,
    ) {
        val fetched = SavedCandles(clock.now(), candles)
        showCandles(interval, fetched)
        move(ChartEvent.LoadOk)
        failures = 0
        failuresOfHost = 0
        withContext(NonCancellable) { save(interval, fetched) }
    }

    private suspend fun save(
        interval: String,
        fetched: SavedCandles,
    ) {
        try {
            store.save(interval, fetched.candles, fetched.fetchedAt)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // The candles are on screen, and the next fetch saves again (3.6).
            return
        }
    }

    private fun askedToWaitFor(asked: Duration) {
        price.restAskedToWait(asked)
        move(ChartEvent.LoadFailed)
        planRetry()
    }

    private fun fetchFailed() {
        move(ChartEvent.LoadFailed)
        planRetry(waitAfter(failures, random))
        failures++
        if (!network.online.value) return
        failuresOfHost++
        if (failuresOfHost == FAILURES_TO_SWITCH_HOST) {
            failuresOfHost = 0
            onBackup = !onBackup
        }
    }

    private fun planRetry(wait: Duration = Duration.ZERO) {
        retryJob?.cancel()
        retryJob =
            scope.launch {
                delay(wait)
                waitForBinance()
                fetchAfter(ChartEvent.Retry)
            }
    }

    private fun joinHost(host: LiveHost) {
        hostSwitchesSeen = host.switches
        onBackup = host.onBackup
        failuresOfHost = 0
        if (isLoading()) startFetch()
    }

    private fun networkReturned() {
        if (isLoading()) startFetch() else planRetry()
    }

    private fun networkLost() {
        if (!isLoading()) return
        stopFetch()
        fetchFailed()
    }
}
