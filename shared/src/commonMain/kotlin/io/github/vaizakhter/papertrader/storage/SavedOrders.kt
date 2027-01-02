package io.github.vaizakhter.papertrader.storage

import app.cash.sqldelight.db.QueryResult
import io.github.vaizakhter.papertrader.money.Amount
import io.github.vaizakhter.papertrader.money.Balances
import io.github.vaizakhter.papertrader.money.Cents
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Quote
import io.github.vaizakhter.papertrader.money.Satoshis
import io.github.vaizakhter.papertrader.money.Side
import io.github.vaizakhter.papertrader.money.balancesAfter
import io.github.vaizakhter.papertrader.storage.tables.Orders
import io.github.vaizakhter.papertrader.storage.tables.OrdersQueries
import kotlin.time.Instant

private const val USD = "usd"
private const val BTC = "btc"
private const val NOT_FILLED = "not_filled"

internal class SavedOrders(
    private val queries: OrdersQueries,
) {
    fun find(id: String): SavedOrder? = queries.find(id).executeAsOneOrNull()?.let(::savedOrderOf)

    fun page(
        filter: OrderFilter,
        before: Long?,
    ): OrderPage {
        val found =
            queries
                .page(
                    before = before ?: Long.MAX_VALUE,
                    side = sideOf(filter)?.let(::sideText),
                    status = if (filter == OrderFilter.NotFilled) NOT_FILLED else null,
                    count = ORDERS_PER_PAGE + 1L,
                ).executeAsList()
        return OrderPage(
            orders = found.take(ORDERS_PER_PAGE).map(::savedOrderOf),
            hasMore = found.size > ORDERS_PER_PAGE,
            hasAnyOrder = found.isNotEmpty() || queries.hasAny().executeAsOne(),
        )
    }

    // A list of all orders could fill the memory (F-45).
    fun replay(start: Balances): Balances? {
        val filled = queries.filled()
        return filled
            .execute { cursor ->
                var balances: Balances? = start
                while (balances != null && cursor.next().value) {
                    balances = replayOne(filled.mapper(cursor), balances)
                }
                QueryResult.Value(balances)
            }.value
    }

    fun add(
        order: OrderRequest,
        outcome: Outcome,
        at: Instant,
    ) {
        val side = sideText(order.side)
        val (unit, asked) = askedText(order.amount)
        val time = at.toEpochMilliseconds()
        when (outcome) {
            is Outcome.Filled -> {
                queries.addFilled(
                    id = order.id,
                    side = side,
                    unit = unit,
                    asked = asked,
                    usd = outcome.usd.value,
                    btc = outcome.btc.value,
                    price = outcome.price.cents,
                    at = time,
                    usdAfter = outcome.usdAfter.value,
                    btcAfter = outcome.btcAfter.value,
                )
            }

            is Outcome.NotFilled -> {
                val reason = reasonText(outcome.reason)
                queries.addNotFilled(order.id, reason, side, unit, asked, time)
            }
        }
    }
}

private fun replayOne(
    row: Orders,
    before: Balances,
): Balances? {
    val order = filledOf(row)
    val after = balancesAfter(sideOf(row), Quote.Ok(order.usd, order.btc), before)
    return after.takeIf { it == Balances(order.usdAfter, order.btcAfter) }
}

private fun sideOf(filter: OrderFilter): Side? =
    when (filter) {
        OrderFilter.Buys -> Side.Buy
        OrderFilter.Sells -> Side.Sell
        OrderFilter.All, OrderFilter.NotFilled -> null
    }

private fun sideText(side: Side): String =
    when (side) {
        Side.Buy -> "buy"
        Side.Sell -> "sell"
    }

private fun reasonText(reason: Reason): String =
    when (reason) {
        Reason.PriceMoved -> "price_moved"
        Reason.UnderMinimum -> "under_minimum"
        Reason.TooSmall -> "too_small"
        Reason.PriceLost -> "price_lost"
        Reason.SaveFailed -> "save_failed"
    }

private fun askedText(amount: Amount): Pair<String, Long> =
    when (amount) {
        is Amount.Usd -> USD to amount.cents.value
        is Amount.Btc -> BTC to amount.satoshis.value
    }

private fun savedOrderOf(row: Orders): SavedOrder =
    SavedOrder(
        number = row.number,
        id = row.id,
        side = sideOf(row),
        asked = amountOf(row.asked_unit, row.asked),
        at = Instant.fromEpochMilliseconds(row.at),
        outcome = outcomeOf(row),
    )

private fun sideOf(row: Orders): Side = Side.entries.first { sideText(it) == row.side }

private fun amountOf(
    unit: String,
    asked: Long,
): Amount = if (unit == USD) Amount.Usd(Cents(asked)) else Amount.Btc(Satoshis(asked))

private fun outcomeOf(row: Orders): Outcome {
    if (row.reason != null) {
        return Outcome.NotFilled(Reason.entries.first { reasonText(it) == row.reason })
    }
    return filledOf(row)
}

private fun filledOf(row: Orders): Outcome.Filled =
    Outcome.Filled(
        usd = Cents(checkNotNull(row.usd)),
        btc = Satoshis(checkNotNull(row.btc)),
        price = Price(checkNotNull(row.price)),
        usdAfter = Cents(checkNotNull(row.usd_after)),
        btcAfter = Satoshis(checkNotNull(row.btc_after)),
    )
