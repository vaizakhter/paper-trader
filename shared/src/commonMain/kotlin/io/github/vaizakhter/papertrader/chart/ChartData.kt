package io.github.vaizakhter.papertrader.chart

import io.github.vaizakhter.papertrader.price.CandleEvent
import io.github.vaizakhter.papertrader.price.CandleUpdate
import io.github.vaizakhter.papertrader.price.LiveHost
import io.github.vaizakhter.papertrader.price.LivePrice
import io.github.vaizakhter.papertrader.price.Network
import io.github.vaizakhter.papertrader.price.START_INTERVAL
import io.github.vaizakhter.papertrader.price.askedToWait
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private val CANDLE_FETCH_TIMEOUT = 10.seconds
private val LONGEST_CANDLE_WAITS = listOf(1, 2, 4, 8, 16, 30).map { it.seconds }

interface PriceLink {
    val host: StateFlow<LiveHost>

    val candles: Flow<CandleEvent>

    suspend fun waitLeft(): Duration

    fun restAskedToWait(asked: Duration)

    fun changeInterval(interval: String)
}

class LivePriceLink(
    private val livePrice: LivePrice,
) : PriceLink {
    override val host: StateFlow<LiveHost> = livePrice.host

    override val candles: Flow<CandleEvent> = livePrice.candles

    override suspend fun waitLeft(): Duration = livePrice.waitLeft()

    override fun restAskedToWait(asked: Duration) = livePrice.restAskedToWait(asked)

    override fun changeInterval(interval: String) = livePrice.changeInterval(interval)
}

class ChartData(
    private val source: CandleSource,
    private val store: CandleStore,
    private val price: PriceLink,
    private val network: Network,
    dispatcher: CoroutineDispatcher,
    private val clock: Clock,
    private val random: Random,
    private val symbol: String,
    initialInterval: String = START_INTERVAL,
) {
    private val queue = dispatcher.limitedParallelism(1)
    private val scope = CoroutineScope(queue)
    private val shownState = MutableStateFlow<ChartState>(ChartState.Hidden)
    private val shownCandles = MutableStateFlow<List<CandleUpdate>>(emptyList())
    private val shownUpdatedAt = MutableStateFlow<Instant?>(null)

    private var currentInterval = initialInterval
    private var loadedInterval: String? = null
    private var generation = 0
    private var fetchNumber = 0
    private var fetchJob: Job? = null
    private var retryJob: Job? = null
    private var failures = 0
    private var failuresOfHost = 0
    private var localOnBackup = price.host.value.onBackup
    private var hostSwitchesSeen = price.host.value.switches

    val state: StateFlow<ChartState> = shownState.asStateFlow()

    val candles: StateFlow<List<CandleUpdate>> = shownCandles.asStateFlow()

    val updatedAt: StateFlow<Instant?> = shownUpdatedAt.asStateFlow()

    init {
        scope.launch {
            price.host.collect { host ->
                if (host.switches != hostSwitchesSeen) {
                    hostSwitchesSeen = host.switches
                    adoptHost(host)
                }
            }
        }
        scope.launch {
            price.candles.collect { event ->
                when (event) {
                    is CandleEvent.Update -> Unit
                    CandleEvent.Reload -> reloadReady()
                }
            }
        }
        scope.launch {
            network.online.collect { online -> networkChanged(online) }
        }
    }

    fun show() {
        scope.launch { showNow() }
    }

    fun hide() {
        scope.launch {
            generation++
            stopFetch()
            shownState.value = nextChart(shownState.value, ChartEvent.Hide)
        }
    }

    fun changeInterval(interval: String) {
        scope.launch {
            if (interval == currentInterval) return@launch
            generation++
            stopFetch()
            currentInterval = interval
            price.changeInterval(interval)
            if (shownState.value == ChartState.Hidden) {
                clearShown()
                return@launch
            }
            val expected = generation
            val saved = readSaved(interval)
            if (expected != generation) return@launch
            if (saved != null) {
                showSaved(interval, saved)
            } else {
                clearShown()
            }
            shownState.value =
                nextChart(shownState.value, ChartEvent.IntervalChanged(saved != null))
            startFetch()
        }
    }

    fun retry() {
        scope.launch {
            val current = shownState.value
            if (current != ChartState.Failed && current != ChartState.Outdated) return@launch
            retryJob?.cancel()
            retryJob = null
            shownState.value = nextChart(current, ChartEvent.Retry)
            startFetch()
        }
    }

    private suspend fun showNow() {
        if (shownState.value != ChartState.Hidden) return
        generation++
        val expected = generation
        val interval = currentInterval
        val saved = savedForShow(interval)
        if (expected != generation) return
        if (saved != null) {
            showSaved(interval, saved)
        } else {
            clearShown()
        }
        shownState.value = nextChart(shownState.value, ChartEvent.Shown(saved != null))
        startFetch()
    }

    private suspend fun savedForShow(interval: String): SavedCandles? {
        val loaded = shownCandles.value
        val at = shownUpdatedAt.value
        if (loadedInterval == interval && loaded.isNotEmpty() && at != null) {
            return SavedCandles(at, loaded)
        }
        return readSaved(interval)
    }

    private fun showSaved(
        interval: String,
        saved: SavedCandles,
    ) {
        shownCandles.value = saved.candles
        shownUpdatedAt.value = saved.fetchedAt
        loadedInterval = interval
    }

    private fun clearShown() {
        shownCandles.value = emptyList()
        shownUpdatedAt.value = null
        loadedInterval = null
    }

    private suspend fun readSaved(interval: String): SavedCandles? =
        try {
            store.read(interval)?.takeIf { it.candles.isNotEmpty() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }

    private fun startFetch() {
        fetchJob?.cancel()
        retryJob?.cancel()
        retryJob = null
        val number = ++fetchNumber
        val interval = currentInterval
        val expected = generation
        fetchJob = scope.launch { fetch(number, interval, expected) }
    }

    private suspend fun fetch(
        number: Int,
        interval: String,
        expected: Int,
    ) {
        if (number != fetchNumber || expected != generation) return
        if (!network.online.value) {
            fetchFailed(number)
            return
        }
        val wait = price.waitLeft()
        if (wait.isPositive()) {
            delay(wait)
            if (number != fetchNumber || expected != generation) return
            if (!network.online.value) {
                fetchFailed(number)
                return
            }
        }
        val address = klinesAddress(symbol, interval, localOnBackup)
        val reply =
            try {
                withTimeoutOrNull(CANDLE_FETCH_TIMEOUT) { source.get(address) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        if (number != fetchNumber || expected != generation) return
        when (reply) {
            null -> {
                fetchFailed(number)
            }

            is CandleReply.Ok -> {
                val parsed = readKlines(reply.text, interval)
                if (parsed == null) {
                    fetchFailed(number)
                } else {
                    fetchSucceeded(number, interval, parsed)
                }
            }

            is CandleReply.Refused -> {
                val asked = askedToWait(reply.status, reply.retryAfter)
                if (asked != null) {
                    price.restAskedToWait(asked)
                    fetchFailed(number, binanceWait = asked)
                } else {
                    fetchFailed(number)
                }
            }

            CandleReply.Failed -> {
                fetchFailed(number)
            }
        }
    }

    private suspend fun fetchSucceeded(
        number: Int,
        interval: String,
        parsed: List<CandleUpdate>,
    ) {
        if (number != fetchNumber || interval != currentInterval) return
        val at = clock.now()
        shownCandles.value = parsed
        shownUpdatedAt.value = at
        loadedInterval = interval
        shownState.value = nextChart(shownState.value, ChartEvent.LoadOk)
        retryJob?.cancel()
        retryJob = null
        failures = 0
        failuresOfHost = 0
        withContext(NonCancellable) { saveQuietly(interval, parsed, at) }
    }

    private suspend fun saveQuietly(
        interval: String,
        candles: List<CandleUpdate>,
        at: Instant,
    ) {
        try {
            store.save(interval, candles, at)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return
        }
    }

    private fun fetchFailed(
        number: Int,
        binanceWait: Duration? = null,
    ) {
        if (number != fetchNumber) return
        shownState.value = nextChart(shownState.value, ChartEvent.LoadFailed)
        if (!network.online.value) return
        if (binanceWait != null) {
            scheduleRetry(binanceWait)
            return
        }
        val longest = LONGEST_CANDLE_WAITS.getOrElse(failures) { LONGEST_CANDLE_WAITS.last() }
        val wait = random.nextLong(longest.inWholeMilliseconds + 1).milliseconds
        failures++
        failuresOfHost++
        if (failuresOfHost == 3) {
            failuresOfHost = 0
            localOnBackup = !localOnBackup
        }
        scheduleRetry(wait)
    }

    private fun scheduleRetry(wait: Duration) {
        retryJob?.cancel()
        val expected = generation
        val number = fetchNumber
        retryJob =
            scope.launch {
                if (wait.isPositive()) delay(wait)
                if (expected != generation || number != fetchNumber) return@launch
                val current = shownState.value
                if (current != ChartState.Failed && current != ChartState.Outdated) return@launch
                retryJob = null
                shownState.value = nextChart(current, ChartEvent.Retry)
                startFetch()
            }
    }

    private fun reloadReady() {
        if (shownState.value != ChartState.Ready) return
        retryJob?.cancel()
        retryJob = null
        shownState.value = nextChart(ChartState.Ready, ChartEvent.GapFound)
        startFetch()
    }

    private fun adoptHost(host: LiveHost) {
        localOnBackup = host.onBackup
        failuresOfHost = 0
        val current = shownState.value
        if (current == ChartState.Loading || current == ChartState.Refreshing) {
            startFetch()
        }
    }

    private fun networkChanged(online: Boolean) {
        val current = shownState.value
        if (!online) {
            when (current) {
                ChartState.Loading,
                ChartState.Refreshing,
                -> {
                    fetchNumber++
                    fetchJob?.cancel()
                    fetchJob = null
                    retryJob?.cancel()
                    retryJob = null
                    shownState.value = nextChart(current, ChartEvent.LoadFailed)
                }

                ChartState.Failed,
                ChartState.Outdated,
                -> {
                    retryJob?.cancel()
                    retryJob = null
                }

                ChartState.Hidden,
                ChartState.Ready,
                -> {}
            }
            return
        }
        if (current == ChartState.Failed || current == ChartState.Outdated) {
            retryWhenAllowed()
        }
    }

    private fun retryWhenAllowed() {
        val expected = generation
        scope.launch {
            val wait = price.waitLeft()
            if (expected != generation || !network.online.value) return@launch
            val current = shownState.value
            if (current != ChartState.Failed && current != ChartState.Outdated) return@launch
            if (wait.isPositive()) {
                scheduleRetry(wait)
            } else {
                retryJob?.cancel()
                retryJob = null
                shownState.value = nextChart(current, ChartEvent.Retry)
                startFetch()
            }
        }
    }

    private fun stopFetch() {
        fetchNumber++
        fetchJob?.cancel()
        fetchJob = null
        retryJob?.cancel()
        retryJob = null
    }
}
