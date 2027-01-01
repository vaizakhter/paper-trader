package io.github.vaizakhter.papertrader.storage

import io.github.vaizakhter.papertrader.money.Cents
import io.github.vaizakhter.papertrader.money.Satoshis
import io.github.vaizakhter.papertrader.money.Side
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.milliseconds

internal class ReturnedOrderTest : OrdersTest() {
    // $500 buys 0.00978951 BTC ("Worked money examples"). Selling 0.005 BTC of it gives
    // 0.005 x 51,075.05 = 255.37525, so $255.37 (F-15).
    @Test
    fun `F-29 save and find return every field of a buy, a refused order and a sell`() =
        runTest {
            val trader = openTrader()
            trader.phone.time += 123.milliseconds
            val times = List(3) { trader.phone.time + (it * 7).milliseconds }
            val buy = buy(usd(50_000))
            val tooLittle = buy(usd(499))
            val sell = sell(btc(500_000))

            val bought = trader.fill(buy, price).order
            trader.phone.time = times[1]
            trader.ledger.save(tooLittle, price)
            trader.phone.time = times[2]
            val sold = trader.fill(sell, price).order

            val first =
                SavedOrder(
                    number = 1,
                    id = buy.id,
                    side = Side.Buy,
                    asked = usd(50_000),
                    at = times[0],
                    outcome =
                        Outcome.Filled(
                            usd = Cents(50_000),
                            btc = Satoshis(978_951),
                            price = price,
                            usdAfter = Cents(950_000),
                            btcAfter = Satoshis(978_951),
                        ),
                )
            val second =
                SavedOrder(
                    number = 2,
                    id = tooLittle.id,
                    side = Side.Buy,
                    asked = usd(499),
                    at = times[1],
                    outcome = Outcome.NotFilled(Reason.UnderMinimum),
                )
            val third =
                SavedOrder(
                    number = 3,
                    id = sell.id,
                    side = Side.Sell,
                    asked = btc(500_000),
                    at = times[2],
                    outcome =
                        Outcome.Filled(
                            usd = Cents(25_537),
                            btc = Satoshis(500_000),
                            price = price,
                            usdAfter = Cents(975_537),
                            btcAfter = Satoshis(478_951),
                        ),
                )
            assertEquals(listOf(first, third), listOf(bought, sold))
            val found = listOf(buy, tooLittle, sell).map { trader.ledger.find(it.id) }
            assertEquals(listOf<SavedOrder?>(first, second, third), found)
        }
}
