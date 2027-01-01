package io.github.vaizakhter.papertrader.price

import io.github.vaizakhter.papertrader.money.Price
import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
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
    val liveSince: Duration = Duration.ZERO,
    val retryAt: Duration = Duration.ZERO,
    val failures: Int = 0,
    val failuresOfHost: Int = 0,
    val onBackup: Boolean = false,
    val online: Boolean = true,
    val lastPrice: Price? = null,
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
        val askedToWait: Duration? = null,
    ) : PriceEvent

    data object Timeout : PriceEvent

    data object RetryDue : PriceEvent
}

internal data class DueEvent(
    val at: Duration,
    val event: PriceEvent,
)

private val PRICE_TIME_LIMIT = 10.seconds
private val LONGEST_WAITS = listOf(1, 2, 4, 8, 16, 30).map { it.seconds }
private val LIVE_TIME_TO_RESET = 30.seconds
internal const val FAILURES_TO_SWITCH_HOST = 3

internal fun next(
    memory: PriceMemory,
    event: PriceEvent,
    now: Duration,
    random: Random = Random.Default,
): PriceMemory = decide(resetAfterLongLive(memory, now), event, now, random)

private fun decide(
    memory: PriceMemory,
    event: PriceEvent,
    now: Duration,
    random: Random,
): PriceMemory =
    when (event) {
        PriceEvent.Foreground -> enterForeground(memory, now)
        PriceEvent.Background -> memory.copy(state = PriceState.Stopped)
        is PriceEvent.SocketOpen -> open(memory, event.connection, now)
        is PriceEvent.Message -> read(memory, event, now, random)
        is PriceEvent.Lost -> lose(memory, event, now, random)
        PriceEvent.Timeout -> if (isTimeUp(memory, now)) fail(memory, now, random) else memory
        PriceEvent.RetryDue -> retry(memory, now)
    }

internal fun waitUntil(
    memory: PriceMemory,
    until: Duration,
): PriceMemory {
    val longest = maxOf(until, memory.askedToWaitUntil ?: until)
    return keepWait(memory.copy(askedToWaitUntil = longest))
}

// A retry that is due before the wait ends would be refused and due again without a pause.
private fun keepWait(memory: PriceMemory): PriceMemory {
    val until = memory.askedToWaitUntil ?: return memory
    val isTooEarly = memory.state == PriceState.Disconnected && memory.retryAt < until
    return if (isTooEarly) memory.copy(retryAt = until) else memory
}

// After a wait the app tries at once, also when an older random wait (L-17) ends later.
private fun dropLaterRetry(memory: PriceMemory): PriceMemory {
    val until = memory.askedToWaitUntil ?: return memory
    return memory.copy(retryAt = minOf(memory.retryAt, until))
}

internal fun networkReturns(
    memory: PriceMemory,
    now: Duration,
): PriceMemory =
    when (memory.state) {
        PriceState.Connecting,
        PriceState.Disconnected,
        -> if (mustWait(memory, now)) dropLaterRetry(memory) else connect(memory, now)

        PriceState.Stopped,
        PriceState.Waiting,
        is PriceState.Live,
        -> memory
    }

internal fun nextDueEvent(memory: PriceMemory): DueEvent? =
    when (memory.state) {
        PriceState.Stopped -> {
            null
        }

        PriceState.Connecting,
        PriceState.Waiting,
        is PriceState.Live,
        -> {
            DueEvent(memory.since + PRICE_TIME_LIMIT, PriceEvent.Timeout)
        }

        PriceState.Disconnected -> {
            DueEvent(memory.retryAt, PriceEvent.RetryDue)
        }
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
        memory.state != PriceState.Stopped -> {
            memory
        }

        mustWait(memory, now) -> {
            keepWait(dropLaterRetry(memory.copy(state = PriceState.Disconnected)))
        }

        else -> {
            connect(memory, now)
        }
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
    random: Random,
): PriceMemory {
    if (event.connection != memory.connection) return memory
    return when (val message = event.message) {
        is PriceMessage.GoodPrice -> takeGoodPrice(memory, message, now)

        PriceMessage.BadPrice -> takeBadPrice(memory, now)

        PriceMessage.Lost -> fail(memory, now, random)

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
        lastPrice = message.price,
        since = now,
        liveSince = if (memory.state is PriceState.Live) memory.liveSince else now,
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

private fun resetAfterLongLive(
    memory: PriceMemory,
    now: Duration,
): PriceMemory {
    val isLongLive =
        memory.state is PriceState.Live && now - memory.liveSince >= LIVE_TIME_TO_RESET
    return if (isLongLive) memory.copy(failures = 0, failuresOfHost = 0) else memory
}

private fun lose(
    memory: PriceMemory,
    event: PriceEvent.Lost,
    now: Duration,
    random: Random,
): PriceMemory =
    when {
        event.connection != memory.connection || !hasConnection(memory) -> memory
        event.askedToWait != null -> waitForBinance(memory, until = now + event.askedToWait)
        else -> fail(memory, now, random)
    }

private fun waitForBinance(
    memory: PriceMemory,
    until: Duration,
): PriceMemory = waitUntil(memory.copy(state = PriceState.Disconnected, retryAt = until), until)

private fun fail(
    memory: PriceMemory,
    now: Duration,
    random: Random,
): PriceMemory {
    if (!hasConnection(memory)) return memory
    val failed =
        keepWait(
            memory.copy(
                state = PriceState.Disconnected,
                retryAt = now + waitAfter(memory.failures, random),
                failures = memory.failures + 1,
            ),
        )
    return if (memory.online) countFailureOfHost(failed) else failed
}

internal fun waitAfter(
    failures: Int,
    random: Random,
): Duration {
    val longest = LONGEST_WAITS.getOrElse(failures) { LONGEST_WAITS.last() }
    return random.nextLong(longest.inWholeMilliseconds + 1).milliseconds
}

private fun countFailureOfHost(memory: PriceMemory): PriceMemory {
    val failures = memory.failuresOfHost + 1
    return if (failures == FAILURES_TO_SWITCH_HOST) {
        memory.copy(failuresOfHost = 0, onBackup = !memory.onBackup)
    } else {
        memory.copy(failuresOfHost = failures)
    }
}

internal fun hasConnection(memory: PriceMemory): Boolean =
    when (memory.state) {
        PriceState.Connecting, PriceState.Waiting, is PriceState.Live -> true
        PriceState.Stopped, PriceState.Disconnected -> false
    }

private fun isTimeUp(
    memory: PriceMemory,
    now: Duration,
): Boolean = now - memory.since >= PRICE_TIME_LIMIT

private fun mustWait(
    memory: PriceMemory,
    now: Duration,
): Boolean = waitLeft(memory, now) != null

internal fun waitLeft(
    memory: PriceMemory,
    now: Duration,
): Duration? = memory.askedToWaitUntil?.minus(now)?.takeIf { it.isPositive() }
