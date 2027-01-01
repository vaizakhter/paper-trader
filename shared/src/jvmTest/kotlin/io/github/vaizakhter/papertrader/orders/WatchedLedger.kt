package io.github.vaizakhter.papertrader.orders

import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.storage.Ledger
import io.github.vaizakhter.papertrader.storage.OrderRequest
import io.github.vaizakhter.papertrader.storage.SaveResult
import io.github.vaizakhter.papertrader.storage.SavedOrder
import java.util.Collections

/** The real ledger, which can be slow, and which remembers every key it was sent (F-60, F-67). */
internal class WatchedLedger(
    private val ledger: Ledger,
) : Ledger by ledger {
    val sent: MutableList<String> = Collections.synchronizedList(mutableListOf())
    var beforeSave: suspend () -> Unit = {}
    var afterSave: suspend () -> Unit = {}
    var afterFind: suspend () -> Unit = {}

    override suspend fun save(
        order: OrderRequest,
        price: Price?,
    ): SaveResult {
        sent += order.id
        beforeSave()
        return ledger.save(order, price).also { afterSave() }
    }

    override suspend fun find(id: String): SavedOrder? = ledger.find(id).also { afterFind() }
}
