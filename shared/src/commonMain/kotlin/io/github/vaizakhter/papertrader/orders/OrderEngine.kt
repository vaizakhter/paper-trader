package io.github.vaizakhter.papertrader.orders

import io.github.vaizakhter.papertrader.money.Balances
import io.github.vaizakhter.papertrader.money.Price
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
    internal var priceAtConfirm: Price? = null
        private set
    internal var balancesAtConfirm: Balances? = null
        private set

    fun handle(event: TicketEvent) = change(event)

    fun review() = change(OrderEvent.Review(ids.next()))

    fun confirm() {
        val tapped = state.value as? OrderState.Confirming ?: return
        scope.launch {
            val taking = price.takePrice()
            val submitting = nextOrderState(tapped, OrderEvent.Confirm(taking))
            if (mutableState.compareAndSet(tapped, submitting)) {
                priceAtConfirm = taking
                balancesAtConfirm = balances()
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

    suspend fun checkSaved(): Boolean {
        val unknown = state.value as? OrderState.Unknown ?: return true
        val event =
            try {
                lookFor(unknown.order.id)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                return false
            }
        mutableState.compareAndSet(unknown, nextOrderState(unknown, event))
        return true
    }

    // Each driver throws its own kind of exception (K-6).
    private suspend fun lookFor(id: String): OrderEvent =
        ledger.find(id)?.let { eventOf(it) } ?: OrderEvent.SaveFailed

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
