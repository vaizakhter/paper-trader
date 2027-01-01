package io.github.vaizakhter.papertrader.storage

import io.github.vaizakhter.papertrader.money.Balances
import io.github.vaizakhter.papertrader.money.Price
import kotlin.time.Clock
import kotlin.time.Instant

internal class SaveOrder(
    private val database: PaperTraderDatabase,
    private val clock: Clock,
    private val showWallet: (Wallet) -> Unit,
) {
    private val orders = SavedOrders(database.ordersQueries)

    // Each driver throws its own kind of exception (K-6).
    fun save(
        order: OrderRequest,
        price: Price?,
    ): SaveResult {
        val at = clock.now()
        val attempt =
            try {
                database.transactionWithResult { savedBefore(order.id) ?: trade(order, price, at) }
            } catch (_: Exception) {
                afterError(order.id) ?: return SaveResult.Unknown
            }
        return when (attempt) {
            is Attempt.Saved -> {
                showWallet(attempt.wallet)
                resultOf(order, attempt.order)
            }

            is Attempt.Refused -> {
                saveRefused(order, attempt.outcome, at)
                SaveResult.NotFilled(attempt.outcome.reason)
            }
        }
    }

    private fun savedBefore(id: String): Attempt.Saved? =
        orders.find(id)?.let { Attempt.Saved(it, database.readWallet()) }

    private fun trade(
        order: OrderRequest,
        price: Price?,
        at: Instant,
    ): Attempt {
        val wallet = database.readWallet()
        return when (val outcome = decideOrder(order, price, Balances(wallet.usd, wallet.btc))) {
            is Outcome.NotFilled -> {
                Attempt.Refused(outcome)
            }

            is Outcome.Filled -> {
                orders.add(order, outcome, at)
                database.walletQueries.saveTrade(
                    usd = outcome.usdAfter.value,
                    btc = outcome.btcAfter.value,
                    last_price = outcome.price.cents,
                    last_price_at = at.toEpochMilliseconds(),
                )
                checkNotNull(savedBefore(order.id))
            }
        }
    }

    // A save can report an error and still be in the database (X-11).
    private fun afterError(id: String): Attempt? =
        try {
            database.transactionWithResult {
                savedBefore(id) ?: Attempt.Refused(Outcome.NotFilled(Reason.SaveFailed))
            }
        } catch (_: Exception) {
            null
        }

    private fun saveRefused(
        order: OrderRequest,
        outcome: Outcome.NotFilled,
        at: Instant,
    ) {
        try {
            database.transaction { orders.add(order, outcome, at) }
        } catch (_: Exception) {
            // The user gets the same result without this row, and F-65 allows no second try.
            return
        }
    }

    private fun resultOf(
        order: OrderRequest,
        saved: SavedOrder,
    ): SaveResult {
        if (saved.side != order.side || saved.asked != order.amount) {
            println("F-68: the key of a saved order came with another side, amount or unit")
            return SaveResult.NotFilled(Reason.SaveFailed)
        }
        return when (val outcome = saved.outcome) {
            is Outcome.Filled -> SaveResult.Filled(saved)
            is Outcome.NotFilled -> SaveResult.NotFilled(outcome.reason)
        }
    }
}

private sealed interface Attempt {
    data class Saved(
        val order: SavedOrder,
        val wallet: Wallet,
    ) : Attempt

    data class Refused(
        val outcome: Outcome.NotFilled,
    ) : Attempt
}
