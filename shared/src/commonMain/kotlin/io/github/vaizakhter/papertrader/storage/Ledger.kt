package io.github.vaizakhter.papertrader.storage

import io.github.vaizakhter.papertrader.money.Price
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlin.time.Instant

internal interface Ledger {
    val wallet: StateFlow<Wallet?>

    suspend fun open(): OpenResult

    suspend fun startFresh(): OpenResult

    suspend fun save(
        order: OrderRequest,
        price: Price?,
    ): SaveResult

    suspend fun find(id: String): SavedOrder?

    suspend fun saveLastPrice(last: LastPrice): Boolean

    suspend fun saveCandles(
        interval: String,
        candles: List<SavedCandle>,
        fetchedAt: Instant,
    ): Boolean

    suspend fun readCandles(interval: String): SavedCandleSet?

    fun close(): Job
}

internal sealed interface OpenResult {
    data object Ready : OpenResult

    data object CannotOpen : OpenResult

    data object DoesNotMatch : OpenResult
}
