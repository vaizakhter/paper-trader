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
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private val CANDLE_FETCH_TIMEOUT = 10.seconds
private val TIME_BETWEEN_GAP_FETCHES = 5.seconds
private const val CANDLES_TO_THE_LEFT = 50
private const val MOST_CANDLES = 3_000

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
    private val shownOlder = MutableStateFlow<OlderState>(OlderState.Idle)

    private var currentInterval = START_INTERVAL
    private var loadedInterval: String? = null

    // The state stays Hidden while the saved candles are read.
    private var isOpen = false
    private var readNumber = 0
    private var fetchNumber = 0
    private var fetchJob: Job? = null
    private var retryJob: Job? = null
    private var gapJob: Job? = null
    private var gapPause: Job? = null
    private var olderJob: Job? = null
    private var leftEdge: Instant? = null
    private var failures = 0
    private var failuresOfHost = 0
    private var hostNumber = 0
    private var onBackup = price.host.value.onBackup
    private var hostSwitchesSeen = price.host.value.switches

    val state: StateFlow<ChartState> = shownState.asStateFlow()

    val candles: StateFlow<List<CandleUpdate>> = shownCandles.asStateFlow()

    val updatedAt: StateFlow<Instant?> = shownUpdatedAt.asStateFlow()

    val older: StateFlow<OlderState> = shownOlder.asStateFlow()

    init {
        scope.launch {
            price.host.collect { host -> if (host.switches != hostSwitchesSeen) joinHost(host) }
        }
        scope.launch {
            price.candles.collect { event ->
                // Not reading holds the updates in the fixed buffer of the live price (L-14).
                while (isLoading()) state.first { !isLoading() }
                when (event) {
                    is CandleEvent.Update -> takeLive(event.update)
                    CandleEvent.Reload -> gapFound()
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
            if (shownOlder.value == OlderState.Loading) resetOlder()
            move(ChartEvent.Hide)
        }
    }

    fun changeInterval(interval: String) {
        scope.launch {
            if (interval == currentInterval) return@launch
            currentInterval = interval
            price.changeInterval(interval)
            stopFetch()
            leftEdge = null
            resetOlder()
            move(ChartEvent.IntervalChanged(saved = false))
            showCandles(interval, fetched = null)
            if (isOpen) showSavedAndFetch()
        }
    }

    fun retry() {
        scope.launch { fetchAfter(ChartEvent.Retry) }
    }

    fun showsFrom(oldestOnScreen: Instant) {
        scope.launch {
            leftEdge = oldestOnScreen
            loadOlderNearStart()
        }
    }

    fun retryOlder() {
        scope.launch { loadOlderAfter(OlderEvent.Retry) }
    }

    private fun loadOlderNearStart() {
        val edge = leftEdge ?: return
        val candles = shownCandles.value
        if (shownState.value != ChartState.Ready) return
        if (candles.count { it.start < edge } < CANDLES_TO_THE_LEFT) {
            loadOlderAfter(OlderEvent.NearStart)
        }
    }

    private fun loadOlderAfter(event: OlderEvent) {
        val before = shownOlder.value
        shownOlder.value = nextOlder(before, event)
        if (shownOlder.value != before) startOlder()
    }

    private fun startOlder() {
        olderJob?.cancel()
        olderJob = scope.launch { loadOlder(currentInterval) }
    }

    private suspend fun loadOlder(interval: String) {
        waitForBinance()
        if (shownCandles.value.size >= MOST_CANDLES) return endPage(OlderEvent.PageLast)
        val oldest = shownCandles.value.first().start
        val host = hostNumber
        val reply = request(klinesAddress(symbol, interval, onBackup, before = oldest))
        currentCoroutineContext().ensureActive()
        val asked = (reply as? CandleReply.Refused)?.let { askedToWait(it.status, it.retryAfter) }
        if (asked != null) {
            // A 429 or 418 is not a failed page: it waits and asks again (L-20).
            price.restAskedToWait(asked)
            return loadOlder(interval)
        }
        val page = (reply as? CandleReply.Ok)?.let { readOlderPage(it.text, interval, oldest) }
        countForHost(host, isGood = page != null)
        if (page == null) return endPage(OlderEvent.PageFailed)
        val shown = shownCandles.value
        // A normal fetch during the wait can have added candles at the start.
        val older = page.filter { it.start < shown.first().start }
        val room = (MOST_CANDLES - shown.size).coerceAtLeast(0)
        shownCandles.value = older.takeLast(room) + shown
        val isLast = page.size < CANDLE_LIMIT || shownCandles.value.size >= MOST_CANDLES
        endPage(if (isLast) OlderEvent.PageLast else OlderEvent.PageOk)
        loadOlderNearStart()
    }

    private fun endPage(event: OlderEvent) {
        shownOlder.value = nextOlder(shownOlder.value, event)
    }

    private fun resetOlder() {
        olderJob?.cancel()
        shownOlder.value = nextOlder(shownOlder.value, OlderEvent.Reset)
    }

    private fun isLoading() =
        shownState.value == ChartState.Loading || shownState.value == ChartState.Refreshing

    private fun takeLive(update: CandleUpdate) {
        val isWaiting = shownState.value != ChartState.Ready || gapJob?.isActive == true
        if (isWaiting || update.interval != currentInterval) return
        val joined = joinCandle(shownCandles.value, update)
        if (joined == null) gapFound() else shownCandles.value = joined
    }

    private fun gapFound() {
        if (shownState.value != ChartState.Ready || gapJob?.isActive == true) return
        val pause = gapPause?.takeIf { it.isActive } ?: return fetchGap()
        gapJob =
            scope.launch {
                pause.join()
                fetchGap()
            }
    }

    private fun fetchGap() {
        gapPause = scope.launch { delay(TIME_BETWEEN_GAP_FETCHES) }
        fetchAfter(ChartEvent.GapFound)
    }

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
        gapJob?.cancel()
    }

    private suspend fun fetch(
        number: Int,
        interval: String,
    ) {
        waitForBinance()
        val host = hostNumber
        val reply = request(klinesAddress(symbol, interval, onBackup))
        if (number != fetchNumber) return
        when (reply) {
            is CandleReply.Ok -> {
                val candles = readKlines(reply.text, interval)
                countForHost(host, isGood = candles != null)
                if (candles == null) fetchFailed() else fetchSucceeded(interval, candles)
            }

            is CandleReply.Refused -> {
                val asked = askedToWait(reply.status, reply.retryAfter)
                if (asked == null) countForHost(host, isGood = false)
                if (asked == null) fetchFailed() else askedToWaitFor(asked)
            }

            CandleReply.Failed -> {
                countForHost(host, isGood = false)
                fetchFailed()
            }
        }
    }

    private suspend fun request(address: String): CandleReply =
        try {
            withTimeoutOrNull(CANDLE_FETCH_TIMEOUT) { source.get(address) } ?: CandleReply.Failed
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            CandleReply.Failed
        }

    private suspend fun waitForBinance() {
        while (true) delay(price.waitLeft().takeIf { it.isPositive() } ?: return)
    }

    private suspend fun fetchSucceeded(
        interval: String,
        candles: List<CandleUpdate>,
    ) {
        val fetched = SavedCandles(clock.now(), candles)
        val shown = shownCandles.value
        val joined = joinFetched(shown, candles)
        if (shown.isNotEmpty() && joined.first().start > shown.first().start) {
            leftEdge = null
            resetOlder()
        }
        showCandles(interval, fetched.copy(candles = joined))
        move(ChartEvent.LoadOk)
        failures = 0
        loadOlderNearStart()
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
    }

    // A request can end after the host changed, and then it says nothing about the new one (L-21).
    private fun countForHost(
        host: Int,
        isGood: Boolean,
    ) {
        if (host != hostNumber) return
        if (isGood) {
            failuresOfHost = 0
        } else if (network.online.value) {
            failuresOfHost++
        }
        if (failuresOfHost == FAILURES_TO_SWITCH_HOST) useHost(!onBackup)
    }

    private fun useHost(backup: Boolean) {
        if (backup != onBackup) hostNumber++
        onBackup = backup
        failuresOfHost = 0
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
        useHost(host.onBackup)
        if (isLoading()) startFetch()
    }

    private fun networkReturned() {
        if (shownOlder.value == OlderState.Loading) startOlder()
        if (isLoading()) startFetch() else planRetry()
    }

    private fun networkLost() {
        if (shownOlder.value == OlderState.Loading) {
            olderJob?.cancel()
            endPage(OlderEvent.PageFailed)
        }
        if (!isLoading()) return
        stopFetch()
        fetchFailed()
    }
}
