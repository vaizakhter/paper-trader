package io.github.vaizakhter.papertrader.orders

import io.github.vaizakhter.papertrader.money.Balances
import io.github.vaizakhter.papertrader.price.LivePrice
import io.github.vaizakhter.papertrader.storage.Ledger
import io.github.vaizakhter.papertrader.storage.OrderRequest
import io.github.vaizakhter.papertrader.storage.Outcome
import io.github.vaizakhter.papertrader.storage.SaveResult
import io.github.vaizakhter.papertrader.storage.SavedOrder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal fun interface Ids {
    fun next(): String
}

internal class OrderEngine(
    private val price: LivePrice,
    private val ledger: Ledger,
    private val ids: Ids,
    private val scope: CoroutineScope,
    private val stopsOnWrongBalance: Boolean,
) {
    private val mutableState = MutableStateFlow<OrderState>(OrderState.Empty)
    val state: StateFlow<OrderState> = mutableState.asStateFlow()

    fun handle(event: TicketEvent) = change(event)

    fun review() = change(OrderEvent.Review(ids.next()))

    fun confirm() {
        val tapped = state.value as? OrderState.Confirming ?: return
        scope.launch {
            val submitting = nextOrderState(tapped, OrderEvent.Confirm(price.takePrice()))
            if (mutableState.compareAndSet(tapped, submitting)) {
                change(eventOf(execute(tapped.order)))
            }
        }
    }

    suspend fun execute(order: OrderRequest): SaveResult {
        val submitting = state.value as? OrderState.Submitting
        val atPrice = if (submitting?.order == order) submitting.price else price.takePrice()
        val before = balances()
        val result = ledger.save(order, atPrice)
        if (stopsOnWrongBalance) {
            check(balancesMatch(before, result, balances())) { "Wrong balances after an order" }
        }
        return result
    }

    suspend fun checkSaved() {
        val unknown = state.value as? OrderState.Unknown ?: return
        mutableState.compareAndSet(unknown, nextOrderState(unknown, lookFor(unknown.order.id)))
    }

    // Each driver throws its own kind of exception (K-6).
    private suspend fun lookFor(id: String): OrderEvent =
        try {
            ledger.find(id)?.let { eventOf(it) } ?: OrderEvent.SaveFailed
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            OrderEvent.SaveUnknown
        }

    private fun change(event: OrderEvent) = mutableState.update { nextOrderState(it, event) }

    private fun balances(): Balances? = ledger.wallet.value?.let { Balances(it.usd, it.btc) }
}

private fun eventOf(result: SaveResult): OrderEvent =
    when (result) {
        is SaveResult.Filled -> OrderEvent.SaveOK(result.order)
        is SaveResult.NotFilled -> OrderEvent.RuleFailed(result.reason)
        SaveResult.Unknown -> OrderEvent.SaveUnknown
    }

private fun eventOf(saved: SavedOrder): OrderEvent =
    when (val outcome = saved.outcome) {
        is Outcome.Filled -> OrderEvent.SaveOK(saved)
        is Outcome.NotFilled -> OrderEvent.RuleFailed(outcome.reason)
    }
