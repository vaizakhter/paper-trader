package io.github.vaizakhter.papertrader.storage

import io.github.vaizakhter.papertrader.money.Cents
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Satoshis
import java.io.File
import java.sql.DriverManager
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes

internal const val FILLED_ORDERS = 3

// $500 buys 0.00978951 BTC at $51,075.05, and 0.005 BTC sells for $255.37 (F-15). So:
// 10,000.00 - 500.00 + 255.37 - 500.00 = 9,255.37, and 978,951 - 500,000 + 978,951 = 1,457,902.
internal fun tradedWallet(phone: TestPhone) =
    Wallet(
        usd = Cents(925_537),
        btc = Satoshis(1_457_902),
        lastPrice = LastPrice(Price(5_107_505), phone.time),
    )

internal suspend fun trade(trader: Trader) {
    val price = Price(5_107_505)
    trader.fill(buy(usd(50_000)), price)
    assertEquals(
        SaveResult.NotFilled(Reason.UnderMinimum),
        trader.ledger.save(buy(usd(499)), price),
    )
    trader.phone.time += 1.minutes
    trader.fill(sell(btc(500_000)), price)
    trader.phone.time += 1.minutes
    trader.fill(buy(usd(50_000)), price)
}

internal fun changeWallet(
    database: File,
    change: String,
) {
    withDatabase(database) { assertEquals(1, it.executeUpdate("UPDATE wallet SET $change")) }
}

internal fun saveRows(
    database: File,
    rows: Sequence<OrderRow>,
    usd: Long,
    btc: Long,
) {
    DriverManager.getConnection("jdbc:sqlite:${database.path}").use { connection ->
        connection.createStatement().use {
            // Sums below zero cannot be written otherwise (F-22, F-29).
            it.execute("PRAGMA ignore_check_constraints = ON")
        }
        connection.autoCommit = false
        val marks = ORDER_COLUMNS.split(",").joinToString { "?" }
        connection.prepareStatement("INSERT INTO orders ($ORDER_COLUMNS) VALUES ($marks)").use {
            for (row in rows) {
                row.values().forEachIndexed { index, value -> it.setObject(index + 1, value) }
                it.executeUpdate()
            }
        }
        connection.createStatement().use {
            it.executeUpdate("UPDATE wallet SET usd = $usd, btc = $btc")
        }
        connection.commit()
    }
}

private fun OrderRow.values() =
    listOf(id, status, reason, side, unit, asked, usd, btc, price, at, usdAfter, btcAfter)
