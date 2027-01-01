package io.github.vaizakhter.papertrader.price

import io.github.vaizakhter.papertrader.money.Price
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private const val SCREEN_CHANGES_PER_SECOND = 4
private val TIME_BETWEEN_SCREEN_CHANGES = 1.seconds / SCREEN_CHANGES_PER_SECOND
private val TIME_BETWEEN_INTERVAL_CHANGES = 1.seconds

data class LiveHost(
    val onBackup: Boolean,
    val switches: Int,
)

internal data class Arrival(
    val price: Price,
    val tradeId: Long,
)

class LivePrice(
    private val socket: Socket,
    private val network: Network,
    time: TimeSource.WithComparableMarks,
    dispatcher: CoroutineDispatcher,
    private val random: Random,
    private val symbol: String,
) {
    private val queue = dispatcher.limitedParallelism(1)
    private val scope = CoroutineScope(queue)
    private val appStart = time.markNow()
    private val shownState = MutableStateFlow<PriceState>(PriceState.Stopped)
    private val shownPrice = MutableStateFlow(ShownPrice(PriceStatus.Connecting, lastPrice = null))
    private val shownHost = MutableStateFlow(LiveHost(onBackup = false, switches = 0))

    private val newestArrival = MutableStateFlow<Arrival?>(null)

    private val interval = MutableStateFlow(START_INTERVAL)
    private val candleBuffer = CandleBuffer()
    private val oneAtATime = Mutex()

    private var memory = PriceMemory()
    private var status: PriceStatus = PriceStatus.Connecting

    // network.online can change and change back before watchNetwork runs, and then no event
    // corrects the status.
    private var handledOnline = network.online.value
    private var connection: Job? = null
    private var timer: Job? = null
    private var screenUpdate: Job? = null

    val state: StateFlow<PriceState> = shownState.asStateFlow()

    val shown: StateFlow<ShownPrice> = shownPrice.asStateFlow()

    // Every good price, also one equal to the last, which `shown` cannot tell apart.
    internal val arrivals: StateFlow<Arrival?> = newestArrival.asStateFlow()

    val candles: Flow<CandleEvent> = candleBuffer.events

    val host: StateFlow<LiveHost> = shownHost.asStateFlow()

    init {
        scope.launch { watchNetwork() }
    }

    suspend fun takePrice(): Price? =
        withContext(queue) { priceToTrade(memory, appStart.elapsedNow()) }

    fun enterForeground() {
        scope.launch { handle(PriceEvent.Foreground) }
    }

    fun enterBackground() {
        scope.launch { handle(PriceEvent.Background) }
    }

    fun changeInterval(interval: String) {
        this.interval.value = interval
    }

    suspend fun waitLeft(): Duration = withContext(queue) { waitLeftNow() ?: Duration.ZERO }

    fun restAskedToWait(asked: Duration) {
        scope.launch { follow(waitUntil(memory, until = appStart.elapsedNow() + asked)) }
    }

    private fun handle(event: PriceEvent) =
        follow(
            next(memory.copy(online = network.online.value), event, appStart.elapsedNow(), random),
        )

    private fun follow(decided: PriceMemory) {
        val before = memory
        memory = decided
        noteArrival()
        val retryChanged = memory.retryAt != before.retryAt
        status = nextStatus(status, memory, handledOnline, appStart.elapsedNow(), retryChanged)
        if (memory.onBackup != before.onBackup) {
            shownHost.value = LiveHost(memory.onBackup, switches = shownHost.value.switches + 1)
        }
        val isNewConnection = memory.connection != before.connection
        if (isNewConnection || !hasConnection(memory)) connection?.cancel()
        if (isNewConnection) {
            connection = scope.launch { connect(memory.connection) }
        }
        if (isDueSooner(nextDueEvent(memory), than = nextDueEvent(before))) {
            timer?.cancel()
            timer = scope.launch { watchTime() }
        }
        updateScreen()
    }

    private fun waitLeftNow(): Duration? = waitLeft(memory, appStart.elapsedNow())

    // A later time needs no new timer: watchTime reads the time again when it wakes up.
    private fun isDueSooner(
        due: DueEvent?,
        than: DueEvent?,
    ) = due?.event != than?.event || (due != null && than != null && due.at < than.at)

    private fun noteArrival() {
        val price = memory.lastPrice ?: return
        val tradeId = memory.lastTradeId ?: return
        newestArrival.value = Arrival(price, tradeId)
    }

    private suspend fun connect(number: Int) =
        oneAtATime.withLock {
            // Closing the old connection takes time, and a candle request can get a 429 meanwhile.
            val left = waitLeftNow()
            if (left != null) {
                handle(PriceEvent.Lost(number, askedToWait = left))
                return@withLock
            }
            val first = interval.value
            socket
                .connect(streamAddress(symbol, first, memory.onBackup), intervalMessages(first))
                .catch { emit(SocketEvent.Closed) }
                .collect { read(number, it) }
            handle(PriceEvent.Lost(number))
        }

    private fun intervalMessages(first: String): Flow<String> =
        flow {
            var current = first
            var nextId = 1
            interval.collect {
                while (true) delay(waitLeftNow() ?: break)
                val chosen = interval.value
                if (chosen != current) {
                    val messages = changeIntervalMessages(symbol, current, chosen, nextId)
                    current = chosen
                    nextId += messages.size
                    messages.forEach { emit(it) }
                    delay(TIME_BETWEEN_INTERVAL_CHANGES)
                }
            }
        }

    private suspend fun watchTime() {
        while (true) {
            val due = nextDueEvent(memory) ?: return
            delay(due.at - appStart.elapsedNow())
            handle(due.event)
        }
    }

    private suspend fun watchNetwork() {
        network.online.collect { online ->
            handledOnline = online
            if (online) {
                follow(networkReturns(memory, appStart.elapsedNow()))
            } else {
                handle(PriceEvent.Lost(memory.connection))
            }
        }
    }

    private fun read(
        number: Int,
        event: SocketEvent,
    ) = when (event) {
        SocketEvent.Open -> handle(PriceEvent.SocketOpen(number))
        is SocketEvent.Text -> read(number, readPriceMessage(event.text, symbol))
        is SocketEvent.Refused -> handle(PriceEvent.Lost(number, askedToWait(event)))
        SocketEvent.Closed -> handle(PriceEvent.Lost(number))
    }

    private fun read(
        number: Int,
        message: PriceMessage,
    ) = when (message) {
        is PriceMessage.Candle -> {
            candleBuffer.add(CandleEvent.Update(message.update))
        }

        PriceMessage.BrokenCandle -> {
            candleBuffer.add(CandleEvent.Reload)
        }

        is PriceMessage.GoodPrice,
        PriceMessage.BadPrice,
        PriceMessage.Lost,
        PriceMessage.Reply,
        -> {
            handle(PriceEvent.Message(number, message))
        }
    }

    private fun newestToShow() = ShownPrice(status, memory.lastPrice)

    private fun updateScreen() {
        if (screenUpdate?.isActive == true) return
        screenUpdate =
            scope.launch {
                while (shownState.value != memory.state || shownPrice.value != newestToShow()) {
                    shownState.value = memory.state
                    shownPrice.value = newestToShow()
                    delay(TIME_BETWEEN_SCREEN_CHANGES)
                }
            }
    }
}
