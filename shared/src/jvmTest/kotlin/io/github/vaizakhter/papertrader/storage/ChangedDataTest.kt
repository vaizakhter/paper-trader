package io.github.vaizakhter.papertrader.storage

import io.github.vaizakhter.papertrader.money.Side
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val FIRST = 0
private const val REFUSED = 1
private const val MIDDLE = 2
private const val LAST = 3

internal class ChangedDataTest : OrdersTest() {
    private val oneMoreOrLess =
        listOf(1L, -1L).flatMap { change ->
            listOf<(SavedData) -> SavedData>(
                { it.copy(usd = it.usd + change) },
                { it.copy(btc = it.btc + change) },
            ) +
                listOf(FIRST, MIDDLE, LAST).flatMap { index ->
                    listOf<(OrderRow) -> OrderRow>(
                        { it.copy(usd = it.usd?.plus(change)) },
                        { it.copy(btc = it.btc?.plus(change)) },
                        { it.copy(usdAfter = it.usdAfter?.plus(change)) },
                        { it.copy(btcAfter = it.btcAfter?.plus(change)) },
                    ).map { changeRow -> { data: SavedData -> data.with(index, changeRow) } }
                }
        }

    private val changedOrders =
        listOf<(SavedData) -> SavedData>(
            { data -> data.with(FIRST) { it.copy(side = "sell") } },
            { data -> data.with(MIDDLE) { it.copy(side = "buy") } },
            { it.copy(rows = it.rows - it.rows[FIRST]) },
            { it.copy(rows = it.rows - it.rows[MIDDLE]) },
            { it.copy(rows = it.rows - it.rows[LAST]) },
            { it.copy(rows = emptyList()) },
            { it.copy(rows = listOf(it.rows[FIRST].copy(id = "added")) + it.rows) },
            // The balances after the added order are the saved balances.
            { it.copy(rows = it.rows + it.rows[LAST].copy(id = "added")) },
            // The balances after the added order are right, but the saved balances are older.
            {
                val added = Trade(Side.Buy, usd = 1, btc = 1)
                it.copy(rows = it.rows + filledRow(added, it.usd - 1, it.btc + 1))
            },
            // The same orders in another order give the same end.
            { it.copy(rows = listOf(FIRST, REFUSED, LAST, MIDDLE).map(it.rows::get)) },
            // The end is right again.
            { data ->
                data
                    .with(FIRST) { it.copy(usd = it.usd?.plus(1)) }
                    .with(LAST) { it.copy(usd = it.usd?.minus(1)) }
            },
            { data ->
                data
                    .with(FIRST) { it.copy(btc = it.btc?.plus(1)) }
                    .with(LAST) { it.copy(btc = it.btc?.minus(1)) }
            },
            // Everything fits a start with 1 cent or 1 satoshi too much (B-3).
            { data ->
                val rows = data.rows.map { it.copy(usdAfter = it.usdAfter?.plus(1)) }
                data.copy(rows = rows, usd = data.usd + 1)
            },
            { data ->
                val rows = data.rows.map { it.copy(btcAfter = it.btcAfter?.plus(1)) }
                data.copy(rows = rows, btc = data.btc + 1)
            },
        )

    @Test
    fun `X-16 any changed balance or order blocks trading and all data is kept`() =
        runTest {
            val trader = openTrader()
            trade(trader)
            val wallet = tradedWallet(trader.phone)
            val right = SavedData(trader.rows, wallet.usd.value, wallet.btc.value)
            val phone = openTrader().phone
            phone.closeApp()
            val newFile = phone.database.readBytes()
            saveRows(phone.database, right.rows.asSequence(), right.usd, right.btc)
            assertEquals(OpenResult.Ready, testLedger(phone).open())

            for (change in oneMoreOrLess + changedOrders) {
                val changed = change(right)
                phone.closeApp()
                phone.database.writeBytes(newFile)
                saveRows(phone.database, changed.rows.asSequence(), changed.usd, changed.btc)

                assertBlocked(phone, "$changed")
            }
        }

    @Test
    fun `X-16 a changed balance without any order blocks trading`() =
        runTest {
            for (changed in listOf("usd = 1000001", "usd = 999999", "btc = 1")) {
                val phone = openTrader().phone
                phone.closeApp()
                changeWallet(phone.database, "$changed")

                assertBlocked(phone, changed)
            }
        }

    // Each saved balance is what a 64-bit sum without any limit gives, so only the limits of
    // F-16 and M-1 can find these.
    @Test
    fun `X-16 sums that overflow or go below zero and come back block trading`() =
        runTest {
            val most = Long.MAX_VALUE
            val cases =
                mapOf(
                    "USD below zero" to
                        listOf(Trade(Side.Buy, 1_000_001, 10), Trade(Side.Sell, 2, 1)),
                    "BTC below zero" to listOf(Trade(Side.Sell, 1, 1), Trade(Side.Buy, 1, 2)),
                    "USD overflows" to
                        listOf(
                            Trade(Side.Buy, 1, 10),
                            Trade(Side.Sell, most, 1),
                            Trade(Side.Sell, most, 1),
                        ),
                    "BTC overflows" to
                        listOf(
                            Trade(Side.Buy, 1, most),
                            Trade(Side.Buy, 1, most),
                            Trade(Side.Buy, 1, 5),
                        ),
                )
            for ((case, trades) in cases) {
                val phone = openTrader().phone
                phone.closeApp()
                val rows = wrappedRows(trades)
                val end = rows.last()
                assertTrue(checkNotNull(end.usdAfter) >= 0 && checkNotNull(end.btcAfter) >= 0, case)
                saveRows(phone.database, rows.asSequence(), end.usdAfter, end.btcAfter)

                assertBlocked(phone, case)
            }
        }

    @Test
    fun `X-16 Try again opens the data when it is right again`() =
        runTest {
            val trader = openTrader()
            trade(trader)
            changeWallet(trader.phone.database, "usd = usd + 1")
            assertEquals(OpenResult.DoesNotMatch, trader.ledger.open())
            assertEquals(null, trader.ledger.wallet.value)
            assertEquals(OpenResult.DoesNotMatch, trader.ledger.open())
            changeWallet(trader.phone.database, "usd = usd - 1")

            assertEquals(OpenResult.Ready, trader.ledger.open())

            trader.assertWallet(tradedWallet(trader.phone))
            trader.fill(buy(usd(50_000)), price)
        }

    @Test
    fun `X-16 Start fresh keeps the data that does not match and starts a new user`() =
        runTest {
            val trader = openTrader()
            trade(trader)
            changeWallet(trader.phone.database, "usd = usd + 1")
            val cells = readCells(trader.phone.database)
            assertEquals(OpenResult.DoesNotMatch, trader.ledger.open())

            assertEquals(OpenResult.Ready, trader.ledger.startFresh())

            trader.assertWallet(newUser)
            assertEquals(emptyList(), trader.rows)
            val folders = trader.phone.oldData.listFiles()
            val moved = folders.orEmpty().single()
            assertEquals(cells, readCells(File(moved, DATABASE_NAME)))
            trader.phone.closeApp()
            assertEquals(OpenResult.Ready, testLedger(trader.phone).open())
        }

    private suspend fun assertBlocked(
        phone: TestPhone,
        case: String,
    ) {
        val cells = readCells(phone.database)
        val ledger = testLedger(phone)

        assertEquals(OpenResult.DoesNotMatch, ledger.open(), case)

        assertEquals(null, ledger.wallet.value, case)
        assertFalse(ledger.save(buy(usd(50_000)), price) is SaveResult.Filled, case)
        ledger.saveLastPrice(lastPrice)
        assertEquals(null, ledger.wallet.value, case)
        assertEquals(cells, readCells(phone.database), case)
        assertFalse(phone.oldData.exists(), case)
        // "Not there" becomes "nothing was traded" on the screen (SM-5).
        val saved = orderRows(phone.database).firstOrNull() ?: return
        val found = runCatching { ledger.find(saved.id) }
        assertTrue(found.isFailure || found.getOrNull() != null, case)
    }

    private fun wrappedRows(trades: List<Trade>): List<OrderRow> {
        var usd = 1_000_000L
        var btc = 0L
        return trades.map { trade ->
            val sign = if (trade.side == Side.Buy) 1 else -1
            usd -= sign * trade.usd
            btc += sign * trade.btc
            filledRow(trade, usd, btc)
        }
    }

    private fun filledRow(
        trade: Trade,
        usdAfter: Long,
        btcAfter: Long,
    ): OrderRow =
        refusedRow(order(trade.side, usd(trade.usd)), "", lastPrice.at).copy(
            status = "filled",
            reason = null,
            usd = trade.usd,
            btc = trade.btc,
            price = price.cents,
            usdAfter = usdAfter,
            btcAfter = btcAfter,
        )

    private data class Trade(
        val side: Side,
        val usd: Long,
        val btc: Long,
    )

    private data class SavedData(
        val rows: List<OrderRow>,
        val usd: Long,
        val btc: Long,
    ) {
        fun with(
            index: Int,
            change: (OrderRow) -> OrderRow,
        ) = copy(rows = rows.toMutableList().also { it[index] = change(it[index]) })
    }
}
