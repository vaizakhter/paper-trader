package io.github.vaizakhter.papertrader.price

import io.github.vaizakhter.papertrader.money.Price
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

sealed interface PriceState {
    data object Stopped : PriceState

    data object Connecting : PriceState

    data object Waiting : PriceState

    data class Live(
        val price: Price,
    ) : PriceState

    data object Disconnected : PriceState
}

internal data class PriceMemory(
    val state: PriceState = PriceState.Stopped,
    val connection: Int = 0,
    val lastTradeId: Long? = null,
    val since: Duration = Duration.ZERO,
    val askedToWaitUntil: Duration? = null,
)

internal sealed interface PriceEvent {
    data object Foreground : PriceEvent

    data object Background : PriceEvent

    data class SocketOpen(
        val connection: Int,
    ) : PriceEvent

    data class Message(
        val connection: Int,
        val message: PriceMessage,
    ) : PriceEvent

    data class Lost(
        val connection: Int,
    ) : PriceEvent

    data object Timeout : PriceEvent

    data object RetryDue : PriceEvent
}

internal val PRICE_TIME_LIMIT = 10.seconds

internal fun next(
    memory: PriceMemory,
    event: PriceEvent,
    now: Duration,
): PriceMemory =
    when (event) {
        PriceEvent.Foreground -> enterForeground(memory, now)
        PriceEvent.Background -> memory.copy(state = PriceState.Stopped)
        is PriceEvent.SocketOpen -> open(memory, event.connection, now)
        is PriceEvent.Message -> read(memory, event, now)
        is PriceEvent.Lost -> if (event.connection == memory.connection) lose(memory) else memory
        PriceEvent.Timeout -> if (isTimeUp(memory, now)) lose(memory) else memory
        PriceEvent.RetryDue -> retry(memory, now)
    }

internal fun priceToTrade(
    memory: PriceMemory,
    now: Duration,
): Price? = (memory.state as? PriceState.Live)?.price?.takeIf { !isTimeUp(memory, now) }

private fun enterForeground(
    memory: PriceMemory,
    now: Duration,
): PriceMemory =
    when {
        memory.state != PriceState.Stopped -> memory
        mustWait(memory, now) -> memory.copy(state = PriceState.Disconnected)
        else -> connect(memory, now)
    }

private fun retry(
    memory: PriceMemory,
    now: Duration,
): PriceMemory {
    val mayConnect = memory.state == PriceState.Disconnected && !mustWait(memory, now)
    return if (mayConnect) connect(memory, now) else memory
}

private fun connect(
    memory: PriceMemory,
    now: Duration,
): PriceMemory =
    memory.copy(
        state = PriceState.Connecting,
        connection = memory.connection + 1,
        lastTradeId = null,
        since = now,
    )

private fun open(
    memory: PriceMemory,
    connection: Int,
    now: Duration,
): PriceMemory {
    val isExpected = memory.state == PriceState.Connecting && connection == memory.connection
    return if (isExpected) memory.copy(state = PriceState.Waiting, since = now) else memory
}

private fun read(
    memory: PriceMemory,
    event: PriceEvent.Message,
    now: Duration,
): PriceMemory {
    if (event.connection != memory.connection) return memory
    return when (val message = event.message) {
        is PriceMessage.GoodPrice -> takeGoodPrice(memory, message, now)

        PriceMessage.BadPrice -> takeBadPrice(memory, now)

        PriceMessage.Lost -> lose(memory)

        is PriceMessage.Candle,
        PriceMessage.BrokenCandle,
        PriceMessage.Reply,
        -> memory
    }
}

private fun takeGoodPrice(
    memory: PriceMemory,
    message: PriceMessage.GoodPrice,
    now: Duration,
): PriceMemory {
    val isOpen = memory.state == PriceState.Waiting || memory.state is PriceState.Live
    if (!isOpen || !isNewer(message.tradeId, memory.lastTradeId)) return memory
    return memory.copy(
        state = PriceState.Live(message.price),
        lastTradeId = message.tradeId,
        since = now,
    )
}

private fun takeBadPrice(
    memory: PriceMemory,
    now: Duration,
): PriceMemory =
    if (memory.state is PriceState.Live) {
        memory.copy(state = PriceState.Waiting, since = now)
    } else {
        memory
    }

private fun lose(memory: PriceMemory): PriceMemory =
    when (memory.state) {
        PriceState.Connecting,
        PriceState.Waiting,
        is PriceState.Live,
        -> memory.copy(state = PriceState.Disconnected)

        PriceState.Stopped,
        PriceState.Disconnected,
        -> memory
    }

private fun isTimeUp(
    memory: PriceMemory,
    now: Duration,
): Boolean = now - memory.since >= PRICE_TIME_LIMIT

private fun mustWait(
    memory: PriceMemory,
    now: Duration,
): Boolean = memory.askedToWaitUntil != null && now < memory.askedToWaitUntil
