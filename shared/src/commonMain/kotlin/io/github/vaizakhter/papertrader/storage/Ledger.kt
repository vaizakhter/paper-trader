package io.github.vaizakhter.papertrader.storage

import kotlinx.coroutines.flow.StateFlow

internal interface Ledger {
    val wallet: StateFlow<Wallet?>

    suspend fun open(): OpenResult

    suspend fun startFresh(): OpenResult

    suspend fun saveLastPrice(last: LastPrice): Boolean
}

internal sealed interface OpenResult {
    data object Ready : OpenResult

    data object CannotOpen : OpenResult
}
