package io.github.vaizakhter.papertrader.storage

import io.github.vaizakhter.papertrader.money.Cents
import io.github.vaizakhter.papertrader.money.Satoshis
import io.github.vaizakhter.papertrader.money.Side
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.days

internal class RightDataTest : OrdersTest() {
    @Test
    fun `X-16 data without any order opens`() =
        runTest {
            assertOpensAgain(openTrader(), newUser)
        }

    @Test
    fun `F-31 orders that are not filled never affect the check`() =
        runTest {
            val trader = openTrader()
            val rows =
                savedReasons.keys.flatMap { reason ->
                    Side.entries.flatMap { side ->
                        listOf(usd(50_000), btc(500_000)).map { asked ->
                            refusedRow(order(side, asked), reason, trader.phone.time)
                        }
                    }
                }
            saveRows(trader.phone.database, rows.asSequence(), usd = 1_000_000, btc = 0)

            assertOpensAgain(trader, newUser)
        }

    @Test
    fun `F-31 filled orders with others between them open`() =
        runTest {
            val trader = openTrader()
            trade(trader)

            assertOpensAgain(trader, tradedWallet(trader.phone))
        }

    // $10,000 buys 10,000 / 51,075.05 = 0.195790312..., so 0.19579031 BTC (F-13). All of it sells
    // for 9,999.9998..., so $9,999.99 (F-15).
    @Test
    fun `X-16 balances of exactly 0 open`() =
        runTest {
            val trader = openTrader()
            trader.fill(buy(usd(1_000_000), wholeBalance = true), price)
            val last = LastPrice(price, trader.phone.time)

            assertOpensAgain(trader, Wallet(Cents(0), Satoshis(19_579_031), last))

            trader.fill(sell(btc(19_579_031), wholeBalance = true), price)
            assertOpensAgain(trader, Wallet(Cents(999_999), Satoshis(0), last))
        }

    @Test
    fun `F-24 orders after the clock is set back are checked by number`() =
        runTest {
            val trader = openTrader()
            trader.fill(buy(usd(50_000)), price)
            trader.phone.time -= 1.days
            trader.fill(sell(btc(978_951), wholeBalance = true), price)

            // 0.00978951 x 51,075.05 = 499.9997..., so $499.99 (F-15).
            val last = LastPrice(price, trader.phone.time)
            assertOpensAgain(trader, Wallet(Cents(999_999), Satoshis(0), last))
        }

    private suspend fun assertOpensAgain(
        trader: Trader,
        expected: Wallet,
    ) {
        assertEquals(OpenResult.Ready, trader.ledger.open())
        trader.assertWallet(expected)
    }
}
