package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.storage.Ledger
import io.github.vaizakhter.papertrader.storage.OrderRequest
import io.github.vaizakhter.papertrader.storage.Reason
import io.github.vaizakhter.papertrader.storage.SaveResult
import kotlinx.coroutines.delay

enum class SaveFault { None, Fail, Unknown }

internal class FaultyLedger(
    private val real: Ledger,
    private val delayMillis: Long,
    private val fault: SaveFault,
) : Ledger by real {
    override suspend fun save(
        order: OrderRequest,
        price: Price?,
    ): SaveResult {
        if (delayMillis != 0L) delay(delayMillis)
        return when (fault) {
            SaveFault.None -> real.save(order, price)
            SaveFault.Fail -> SaveResult.NotFilled(Reason.SaveFailed)
            SaveFault.Unknown -> SaveResult.Unknown
        }
    }
}
