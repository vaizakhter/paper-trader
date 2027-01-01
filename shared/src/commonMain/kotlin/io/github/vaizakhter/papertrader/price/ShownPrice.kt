package io.github.vaizakhter.papertrader.price

import io.github.vaizakhter.papertrader.money.Price
import kotlin.time.Duration

data class ShownPrice(
    val status: PriceStatus,
    val lastPrice: Price?,
)

sealed interface PriceStatus {
    data object Connecting : PriceStatus

    data object Live : PriceStatus

    data object Waiting : PriceStatus

    data object Reconnecting : PriceStatus

    data object Offline : PriceStatus

    data class Busy(
        val left: Duration,
    ) : PriceStatus
}

internal fun nextStatus(
    before: PriceStatus,
    memory: PriceMemory,
    online: Boolean,
    now: Duration,
    retryChanged: Boolean = false,
): PriceStatus =
    when (memory.state) {
        is PriceState.Live -> {
            PriceStatus.Live
        }

        PriceState.Waiting -> {
            PriceStatus.Waiting
        }

        PriceState.Disconnected -> {
            val mustWait = waitLeft(memory, now) != null
            when {
                !online || !mustWait -> statusWithoutConnection(memory, online)
                before is PriceStatus.Busy && !retryChanged -> before
                else -> PriceStatus.Busy(left = memory.retryAt - now)
            }
        }

        PriceState.Stopped,
        PriceState.Connecting,
        -> {
            statusWithoutConnection(memory, online)
        }
    }

private fun statusWithoutConnection(
    memory: PriceMemory,
    online: Boolean,
): PriceStatus =
    when {
        !online -> PriceStatus.Offline
        memory.lastPrice == null -> PriceStatus.Connecting
        else -> PriceStatus.Reconnecting
    }
