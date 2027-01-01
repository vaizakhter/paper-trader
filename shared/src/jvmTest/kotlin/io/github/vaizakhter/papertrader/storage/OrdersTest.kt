package io.github.vaizakhter.papertrader.storage

import io.github.vaizakhter.papertrader.money.Amount
import io.github.vaizakhter.papertrader.money.Cents
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Satoshis
import io.github.vaizakhter.papertrader.money.Side
import java.io.File
import java.sql.ResultSet
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Instant

internal abstract class OrdersTest : SavedDataTest() {
    // $51,075.05, the price of "Worked money examples".
    protected val price = Price(5_107_505)

    protected suspend fun openTrader(phone: TestPhone = newPhone()): Trader =
        Trader(phone).also { assertEquals(OpenResult.Ready, it.ledger.open()) }
}

internal class Trader(
    val phone: TestPhone,
) {
    val files = OrderFiles(phone)
    val ledger: Ledger = SqlLedger(files, phone.clock, phone.dispatcher)
    val rows: List<OrderRow> get() = orderRows(phone.database)

    suspend fun fill(
        order: OrderRequest,
        price: Price,
    ): SaveResult.Filled = assertIs<SaveResult.Filled>(ledger.save(order, price))

    fun assertWallet(
        expected: Wallet?,
        message: String = "",
    ) {
        assertEquals(expected, ledger.wallet.value, message)
        assertEquals(expected, savedWallet(phone.database), message)
    }
}

internal fun usd(cents: Long): Amount = Amount.Usd(Cents(cents))

internal fun btc(satoshis: Long): Amount = Amount.Btc(Satoshis(satoshis))

internal fun order(
    side: Side,
    amount: Amount,
    wholeBalance: Boolean = false,
    id: String = UUID.randomUUID().toString(),
) = OrderRequest(id, side, amount, wholeBalance)

internal fun buy(
    amount: Amount,
    wholeBalance: Boolean = false,
) = order(Side.Buy, amount, wholeBalance)

internal fun sell(
    amount: Amount,
    wholeBalance: Boolean = false,
) = order(Side.Sell, amount, wholeBalance)

internal data class OrderRow(
    val id: String,
    val status: String,
    val reason: String?,
    val side: String,
    val unit: String,
    val asked: Long,
    val usd: Long? = null,
    val btc: Long? = null,
    val price: Long? = null,
    val at: Long,
    val usdAfter: Long? = null,
    val btcAfter: Long? = null,
)

internal const val ORDER_COLUMNS =
    "id, status, reason, side, asked_unit, asked, usd, btc, price, at, usd_after, btc_after"

internal fun orderRow(result: ResultSet): OrderRow {
    fun whole(column: String) = (result.getObject(column) as Number?)?.toLong()
    return OrderRow(
        id = result.getString("id"),
        status = result.getString("status"),
        reason = result.getString("reason"),
        side = result.getString("side"),
        unit = result.getString("asked_unit"),
        asked = result.getLong("asked"),
        usd = whole("usd"),
        btc = whole("btc"),
        price = whole("price"),
        at = result.getLong("at"),
        usdAfter = whole("usd_after"),
        btcAfter = whole("btc_after"),
    )
}

internal fun orderRows(database: File): List<OrderRow> =
    withDatabase(database) {
        val result = it.executeQuery("SELECT $ORDER_COLUMNS FROM orders ORDER BY number")
        buildList { while (result.next()) add(orderRow(result)) }
    }

internal fun savedWallet(database: File): Wallet {
    val (usd, btc, price, at) = walletRows(database).single()
    val last =
        if (price == null || at == null) {
            null
        } else {
            LastPrice(Price(price), Instant.fromEpochMilliseconds(at))
        }
    return Wallet(Cents(checkNotNull(usd)), Satoshis(checkNotNull(btc)), last)
}

internal fun refusedRow(
    order: OrderRequest,
    reason: String,
    at: Instant,
): OrderRow {
    val (unit, asked) = askedFor(order.amount)
    return OrderRow(
        id = order.id,
        status = "not_filled",
        reason = reason,
        side = sideText(order.side),
        unit = unit,
        asked = asked,
        at = at.toEpochMilliseconds(),
    )
}

internal fun sideText(side: Side): String =
    when (side) {
        Side.Buy -> "buy"
        Side.Sell -> "sell"
    }

internal fun askedFor(amount: Amount): Pair<String, Long> =
    when (amount) {
        is Amount.Usd -> "usd" to amount.cents.value
        is Amount.Btc -> "btc" to amount.satoshis.value
    }
