package io.github.vaizakhter.papertrader.storage

import io.github.vaizakhter.papertrader.money.Amount
import io.github.vaizakhter.papertrader.money.Cents
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Satoshis
import io.github.vaizakhter.papertrader.money.Side
import kotlin.time.Instant

internal data class OrderRequest(
    val id: String,
    val side: Side,
    val amount: Amount,
    val wholeBalance: Boolean,
)

internal data class SavedOrder(
    val number: Long,
    val id: String,
    val side: Side,
    val asked: Amount,
    val at: Instant,
    val outcome: Outcome,
)

internal sealed interface Outcome {
    data class Filled(
        val usd: Cents,
        val btc: Satoshis,
        val price: Price,
        val usdAfter: Cents,
        val btcAfter: Satoshis,
    ) : Outcome

    data class NotFilled(
        val reason: Reason,
    ) : Outcome
}

internal enum class Reason { PriceMoved, UnderMinimum, TooSmall, PriceLost, SaveFailed }

internal sealed interface SaveResult {
    data class Filled(
        val order: SavedOrder,
    ) : SaveResult

    data class NotFilled(
        val reason: Reason,
    ) : SaveResult

    data object Unknown : SaveResult
}
