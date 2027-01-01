package io.github.vaizakhter.papertrader.storage

import io.github.vaizakhter.papertrader.money.Cents
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Satoshis
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

internal class SaveOrderTest : OrdersTest() {
    // Source: the Example column of "Fields of a saved order".
    @Test
    fun `F-29 a 500 dollar buy is saved with every field`() =
        runTest {
            val trader = openTrader()
            trader.phone.time += 123.milliseconds
            val order = buy(usd(50_000))

            trader.fill(order, price)

            val row =
                OrderRow(
                    id = order.id,
                    status = "filled",
                    reason = null,
                    side = "buy",
                    unit = "usd",
                    asked = 50_000,
                    usd = 50_000,
                    btc = 978_951,
                    price = 5_107_505,
                    at = trader.phone.time.toEpochMilliseconds(),
                    usdAfter = 950_000,
                    btcAfter = 978_951,
                )
            assertEquals(listOf(row), trader.rows)
        }

    @Test
    fun `F-21 a buy saves both balances and the last price`() =
        runTest {
            val trader = openTrader()
            trader.phone.time += 123.milliseconds

            trader.fill(buy(usd(50_000)), price)

            val last = LastPrice(price, trader.phone.time)
            trader.assertWallet(Wallet(Cents(950_000), Satoshis(978_951), last))
        }

    // Source: "Worked money examples", added up by hand from $10,000.00. The first buy costs
    // 0.1 x 51,075.05 = 5,107.505, so $5,107.51.
    @Test
    fun `M-2 the worked examples in a row give the balances of a hand calculation`() =
        runTest {
            val trader = openTrader()
            val orders =
                listOf(
                    buy(btc(10_000_000)) to (489_249L to 10_000_000L),
                    sell(usd(20_000)) to (509_249L to 9_608_419L),
                    sell(usd(10_000)) to (519_249L to 9_412_628L),
                    sell(btc(500_000)) to (544_786L to 8_912_628L),
                    buy(btc(1_000_000)) to (493_710L to 9_912_628L),
                    buy(usd(50_000)) to (443_710L to 10_891_579L),
                )

            orders.forEach { (order, _) -> trader.fill(order, price) }

            val last = LastPrice(price, trader.phone.time)
            val (usdAfter, btcAfter) = orders.last().second
            assertEquals(orders.map { it.second }, trader.rows.map { it.usdAfter to it.btcAfter })
            trader.assertWallet(
                Wallet(Cents(checkNotNull(usdAfter)), Satoshis(checkNotNull(btcAfter)), last),
            )
        }

    // Source: F-11, F-16 and `Reason` in design.md. 0.2 BTC costs $10,215.01.
    // 9,769 satoshis are worth $4.98, and 9,790 are worth $5.00.
    @Test
    fun `F-65 a refused order is saved with its reason and changes nothing`() =
        runTest {
            val refused =
                listOf(
                    buy(btc(20_000_000)) to "price_moved",
                    buy(usd(1_000_001)) to "price_moved",
                    sell(btc(978_952)) to "price_moved",
                    sell(usd(50_001)) to "price_moved",
                    buy(usd(92_233_720_369)) to "price_moved",
                    sell(btc(Long.MAX_VALUE)) to "price_moved",
                    buy(usd(499)) to "under_minimum",
                    buy(usd(499), wholeBalance = true) to "under_minimum",
                    sell(usd(499)) to "under_minimum",
                    sell(btc(9_769)) to "under_minimum",
                    sell(btc(1)) to "too_small",
                )
            for ((order, reason) in refused) {
                val trader = openTrader()
                trader.fill(buy(usd(50_000)), price)
                val before = trader.ledger.wallet.value
                val rows = trader.rows
                trader.phone.time += 1.minutes

                val result = trader.ledger.save(order, price)

                assertEquals(SaveResult.NotFilled(savedReasons.getValue(reason)), result, "$order")
                trader.assertWallet(before, "$order")
                assertEquals(rows + refusedRow(order, reason, trader.phone.time), trader.rows)
                trader.phone.closeApp()
            }
        }

    @Test
    fun `F-11 an order of exactly 5 dollars fills`() =
        runTest {
            val trader = openTrader()

            val orders = listOf(buy(usd(500)), buy(usd(50_000)), sell(usd(500)), sell(btc(9_790)))
            orders.forEach { trader.fill(it, price) }

            assertEquals(listOf(500L, 50_000L, 500L, 500L), trader.rows.map { it.usd })
        }

    // $5.00 buys 9,789 satoshis. At $4,090.00 they are worth 40.03 cents, at $100.00 0.98 cents.
    @Test
    fun `F-11 a whole balance worth 40 cents can be sold, but not a part or less than 1 cent`() =
        runTest {
            val trader = openTrader()
            trader.fill(buy(usd(500)), price)
            val low = Price(409_000)

            val part = trader.ledger.save(sell(btc(9_789)), low)
            val worthless = trader.ledger.save(sell(btc(9_789), wholeBalance = true), Price(10_000))
            trader.fill(sell(btc(9_789), wholeBalance = true), low)

            assertEquals(SaveResult.NotFilled(Reason.UnderMinimum), part)
            assertEquals(SaveResult.NotFilled(Reason.TooSmall), worthless)
            val last = LastPrice(low, trader.phone.time)
            trader.assertWallet(Wallet(Cents(999_540), Satoshis(0), last))
        }

    @Test
    fun `M-5 100 percent leaves exactly 0`() =
        runTest {
            val trader = openTrader()

            trader.fill(buy(usd(1_000_000), wholeBalance = true), price)
            val bought = checkNotNull(trader.ledger.wallet.value)
            trader.fill(sell(btc(bought.btc.value), wholeBalance = true), price)

            assertEquals(Cents(0), bought.usd)
            assertEquals(0, trader.rows.last().btcAfter)
        }

    @Test
    fun `F-66 a new order without a live price is saved as price_lost`() =
        runTest {
            val trader = openTrader()
            val order = buy(usd(50_000))

            val result = trader.ledger.save(order, price = null)

            assertEquals(SaveResult.NotFilled(Reason.PriceLost), result)
            trader.assertWallet(newUser)
            assertEquals(
                listOf(refusedRow(order, "price_lost", trader.phone.time)),
                trader.rows,
            )
        }

    @Test
    fun `M-10 an order uses the balance in the database, not an old one in memory`() =
        runTest {
            val phone = newPhone()
            val outOfDate = openTrader(phone)
            openTrader(phone).fill(buy(usd(900_000)), price)
            assertEquals(newUser, outOfDate.ledger.wallet.value)

            val tooMuch = outOfDate.ledger.save(buy(usd(200_000)), price)
            outOfDate.fill(buy(usd(100_000)), price)

            assertEquals(SaveResult.NotFilled(Reason.PriceMoved), tooMuch)
            assertEquals(0, outOfDate.rows.last().usdAfter)
            outOfDate.assertWallet(replay(outOfDate.rows))
        }

    @Test
    fun `F-23 the balances in memory change only after the save`() =
        runTest {
            val trader = openTrader()
            val seen = mutableListOf<Wallet?>()
            var saved = false
            trader.files.onStep = {
                saved = saved || it.isSaved
                if (!saved) seen += trader.ledger.wallet.value
            }

            trader.fill(buy(usd(50_000)), price)

            assertEquals(setOf<Wallet?>(newUser), seen.toSet())
        }

    @Test
    fun `X-15 an order after the clock is set back one day has the higher number`() =
        runTest {
            val trader = openTrader()
            val start = trader.phone.time
            val orders = List(3) { buy(usd(50_000)) }

            for (order in orders) {
                trader.fill(order, price)
                trader.phone.time -= 1.days
            }

            assertEquals(orders.map { it.id }, trader.rows.map { it.id })
            val times = List(3) { (start - it.days).toEpochMilliseconds() }
            assertEquals(times, trader.rows.map { it.at })
        }

    @Test
    fun `B-8 orders and balances are the same after a restart`() =
        runTest {
            val phone = newPhone()
            val trader = openTrader(phone)
            val filled = trader.fill(buy(usd(50_000)), price)
            val refused = buy(usd(499))
            trader.ledger.save(refused, price)
            val savedRefusal = assertNotNull(trader.ledger.find(refused.id))
            val rows = trader.rows
            val wallet = trader.ledger.wallet.value
            phone.closeApp()

            val restarted = openTrader(phone)

            restarted.assertWallet(wallet)
            assertEquals(rows, restarted.rows)
            assertEquals(filled.order, restarted.ledger.find(rows.first().id))
            assertEquals(savedRefusal, restarted.ledger.find(refused.id))
        }

    @Test
    fun `X-11 only a saved key is found`() =
        runTest {
            val trader = openTrader()
            val order = buy(usd(50_000))
            val before = trader.ledger.find(order.id)

            val filled = trader.fill(order, price)

            assertEquals(null, before)
            assertEquals(filled.order, trader.ledger.find(order.id))
            assertEquals(null, trader.ledger.find(buy(usd(50_000)).id))
        }

    @Test
    fun `F-37 an order is never saved or read on the thread that asks`() =
        runTest {
            val trader = openTrader()
            val order = buy(usd(50_000))

            trader.fill(order, price)
            trader.ledger.save(order.copy(id = "refused"), price = null)
            trader.ledger.find(order.id)

            assertFalse(Thread.currentThread() in trader.phone.threads)
        }
}
