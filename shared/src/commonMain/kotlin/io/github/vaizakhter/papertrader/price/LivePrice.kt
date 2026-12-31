package io.github.vaizakhter.papertrader.price

import io.github.vaizakhter.papertrader.money.Price
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private const val SCREEN_CHANGES_PER_SECOND = 4
private val TIME_BETWEEN_SCREEN_CHANGES = 1.seconds / SCREEN_CHANGES_PER_SECOND

class LivePrice(
    private val socket: Socket,
    network: Network,
    time: TimeSource.WithComparableMarks,
    dispatcher: CoroutineDispatcher,
    random: Random,
    private val symbol: String,
) {
    private val queue = dispatcher.limitedParallelism(1)
    private val scope = CoroutineScope(queue)
    private val appStart = time.markNow()
    private val shownState = MutableStateFlow<PriceState>(PriceState.Stopped)

    private var memory = PriceMemory()
    private var connection: Job? = null
    private var screenUpdate: Job? = null

    val state: StateFlow<PriceState> = shownState.asStateFlow()

    suspend fun takePrice(): Price? =
        withContext(queue) { priceToTrade(memory, appStart.elapsedNow()) }

    fun enterForeground() {
        scope.launch { handle(PriceEvent.Foreground) }
    }

    fun enterBackground() {
        scope.launch { handle(PriceEvent.Background) }
    }

    private fun handle(event: PriceEvent) {
        val before = memory
        memory = next(before, event, appStart.elapsedNow())
        if (memory.connection != before.connection) connection = connect(memory.connection)
        if (memory.state == PriceState.Stopped || memory.state == PriceState.Disconnected) {
            connection?.cancel()
        }
        updateScreen()
    }

    private fun connect(number: Int): Job =
        scope.launch {
            launch { watchTime() }
            socket.connect(streamAddress(symbol), send = emptyFlow()).collect {
                handle(priceEvent(number, it))
            }
        }

    private suspend fun CoroutineScope.watchTime() {
        while (isActive) {
            delay(memory.since + PRICE_TIME_LIMIT - appStart.elapsedNow())
            handle(PriceEvent.Timeout)
        }
    }

    private fun priceEvent(
        number: Int,
        event: SocketEvent,
    ): PriceEvent =
        when (event) {
            SocketEvent.Open -> {
                PriceEvent.SocketOpen(number)
            }

            is SocketEvent.Text -> {
                PriceEvent.Message(number, readPriceMessage(event.text, symbol))
            }

            is SocketEvent.Refused,
            SocketEvent.Closed,
            -> {
                PriceEvent.Lost(number)
            }
        }

    private fun updateScreen() {
        if (screenUpdate?.isActive == true) return
        screenUpdate =
            scope.launch {
                while (shownState.value != memory.state) {
                    shownState.value = memory.state
                    delay(TIME_BETWEEN_SCREEN_CHANGES)
                }
            }
    }
}
