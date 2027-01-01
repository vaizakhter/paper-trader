package io.github.vaizakhter.papertrader.storage

import io.github.vaizakhter.papertrader.money.Amount
import io.github.vaizakhter.papertrader.money.Cents
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Satoshis
import io.github.vaizakhter.papertrader.money.Side
import java.io.File
import java.sql.Statement
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

internal enum class OrderKind(
    val side: Side,
    val isFilled: Boolean,
) {
    FilledBuy(Side.Buy, isFilled = true),
    FilledSell(Side.Sell, isFilled = true),
    RefusedBuy(Side.Buy, isFilled = false),
    RefusedSell(Side.Sell, isFilled = false),
}

// Source: F-70, and "Status" in "Fields of a saved order".
private val conditions =
    mapOf(
        OrderFilter.All to "1 = 1",
        OrderFilter.Buys to "side = 'buy'",
        OrderFilter.Sells to "side = 'sell'",
        OrderFilter.NotFilled to "status = 'not_filled'",
    )

internal fun Statement.ordersOf(filter: OrderFilter): List<SavedOrder> {
    val condition = conditions.getValue(filter)
    val rows =
        executeQuery(
            "SELECT number, $ORDER_COLUMNS FROM orders WHERE $condition ORDER BY number DESC",
        )
    return buildList { while (rows.next()) add(orderOf(rows.getLong("number"), orderRow(rows))) }
}

internal fun ordersOf(
    database: File,
    filter: OrderFilter,
): List<SavedOrder> = withDatabase(database) { it.ordersOf(filter) }

private fun orderOf(
    number: Long,
    row: OrderRow,
) = SavedOrder(
    number = number,
    id = row.id,
    side = if (row.side == "buy") Side.Buy else Side.Sell,
    asked =
        if (row.unit == "usd") Amount.Usd(Cents(row.asked)) else Amount.Btc(Satoshis(row.asked)),
    at = Instant.fromEpochMilliseconds(row.at),
    outcome =
        if (row.status == "filled") {
            Outcome.Filled(
                usd = Cents(checkNotNull(row.usd)),
                btc = Satoshis(checkNotNull(row.btc)),
                price = Price(checkNotNull(row.price)),
                usdAfter = Cents(checkNotNull(row.usdAfter)),
                btcAfter = Satoshis(checkNotNull(row.btcAfter)),
            )
        } else {
            Outcome.NotFilled(savedReasons.getValue(checkNotNull(row.reason)))
        },
)

/**
 * Saves orders of these kinds, the first one as number 1. Every value differs from its neighbours.
 * Each order is older than the one before it, because the number decides and not the time (F-24).
 */
internal suspend fun saveOrders(
    phone: TestPhone,
    kinds: List<OrderKind>,
) {
    assertEquals(OpenResult.Ready, testLedger(phone).open())
    phone.closeApp()
    // B-3: $10,000.00 and 0 BTC.
    var usd = 1_000_000L
    var btc = 0L
    val rows =
        kinds.mapIndexed { index, kind ->
            val asked = if (index % 2 == 0) usd(index + 1L) else btc(index + 1L)
            val request = order(kind.side, asked, id = "order-${index + 1}")
            val reason = savedReasons.keys.elementAt(index % savedReasons.size)
            val refused = refusedRow(request, reason, phone.time - index.minutes)
            if (!kind.isFilled) return@mapIndexed refused
            val tradedUsd = 1L + index % 3
            val tradedBtc = if (kind.side == Side.Buy) 10_000L + index % 7 else 1L + index % 7
            val sign = if (kind.side == Side.Buy) 1 else -1
            usd -= sign * tradedUsd
            btc += sign * tradedBtc
            refused.copy(
                status = "filled",
                reason = null,
                usd = tradedUsd,
                btc = tradedBtc,
                price = 5_107_505L + index,
                usdAfter = usd,
                btcAfter = btc,
            )
        }
    saveRows(phone.database, rows.asSequence(), usd, btc)
}
