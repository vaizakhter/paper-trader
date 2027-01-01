package io.github.vaizakhter.papertrader.storage

import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Side
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

internal class SameOrderTest : OrdersTest() {
    @Test
    fun `F-17 the same order sent 100 times is one order with one result`() =
        runTest {
            val trader = openTrader()
            val order = buy(usd(50_000))

            val results = List(100) { trader.ledger.save(order, price) }

            assertEquals(1, results.toSet().size)
            assertEquals(listOf(order.id), trader.rows.map { it.id })
            assertEquals(
                950_000,
                trader.ledger.wallet.value
                    ?.usd
                    ?.value,
            )
        }

    @Test
    fun `F-66 a filled order sent again gives the saved result and changes nothing`() =
        runTest {
            val otherPrices =
                listOf(
                    "no live price" to null,
                    "price doubled" to Price(10_215_010),
                    "price too low for 1 cent" to Price(1),
                )
            for ((case, newPrice) in otherPrices) {
                val trader = openTrader()
                val order = buy(usd(1_000_000), wholeBalance = true)
                val first = trader.fill(order, price)
                val wallet = trader.ledger.wallet.value
                val rows = trader.rows
                trader.phone.time += 1.minutes

                assertEquals(first, trader.ledger.save(order, newPrice), case)

                trader.assertWallet(wallet, case)
                assertEquals(rows, trader.rows, case)
                trader.phone.closeApp()
            }
        }

    @Test
    fun `F-66 a filled order sent again after a restart gives the saved result`() =
        runTest {
            val phone = newPhone()
            val order = buy(usd(1_000_000))
            val first = openTrader(phone).fill(order, price)
            phone.closeApp()
            val restarted = openTrader(phone)

            assertEquals(first, restarted.ledger.save(order, price))

            assertEquals(1, restarted.rows.size)
            restarted.assertWallet(replay(restarted.rows))
        }

    @Test
    fun `F-66 an order that was not filled does not run again when it could fill`() =
        runTest {
            val refused =
                listOf(
                    Triple(buy(btc(20_000_000)), price, Reason.price_moved),
                    Triple(buy(btc(9_000)), price, Reason.under_minimum),
                    Triple(buy(usd(1_000)), Price(200_000_000_000), Reason.too_small),
                    Triple(buy(usd(1_000)), null, Reason.price_lost),
                )
            // At $25,000.00 the first costs $5,000.00. At $60,000.00 the second costs $5.40.
            val goodPrices = listOf(Price(2_500_000), Price(6_000_000), price, price)
            for ((case, goodPrice) in refused.zip(goodPrices)) {
                val (order, badPrice, reason) = case
                val trader = openTrader()
                assertEquals(SaveResult.NotFilled(reason), trader.ledger.save(order, badPrice))
                val rows = trader.rows

                val again = trader.ledger.save(order, goodPrice)

                assertEquals(SaveResult.NotFilled(reason), again)
                assertEquals(rows, trader.rows)
                trader.assertWallet(newUser)
                trader.fill(order.copy(id = "a new key"), goodPrice)
                trader.phone.closeApp()
            }
        }

    // The screen shows "Save failed" for it (F-68), and a second result with this key cannot be
    // saved (F-69).
    @Test
    fun `F-68 a saved key with another side, amount or unit is refused and changes nothing`() =
        runTest {
            for (firstPrice in listOf(price, null)) {
                for (newPrice in listOf(price, null)) {
                    val trader = openTrader()
                    val order = buy(usd(50_000))
                    trader.ledger.save(order, firstPrice)
                    val wallet = trader.ledger.wallet.value
                    val rows = trader.rows
                    val changed =
                        listOf(
                            order.copy(amount = usd(60_000)),
                            order.copy(amount = btc(50_000)),
                            order.copy(side = Side.Sell),
                        )

                    val results = changed.map { trader.ledger.save(it, newPrice) }

                    val refused = SaveResult.NotFilled(Reason.save_failed)
                    assertEquals(changed.map { refused }, results)
                    trader.assertWallet(wallet)
                    assertEquals(rows, trader.rows)
                    trader.phone.closeApp()
                }
            }
        }

    @Test
    fun `F-17 two equal orders with two keys are two orders`() =
        runTest {
            val trader = openTrader()

            repeat(2) { trader.fill(buy(usd(50_000)), price) }

            assertEquals(listOf<Long?>(950_000, 900_000), trader.rows.map { it.usdAfter })
        }

    @Test
    fun `F-66 the key is checked in the transaction that saves the order`() =
        runTest {
            val trader = openTrader()
            val steps = mutableListOf<Step>()
            val order = buy(usd(50_000))
            trader.files.onStep = { step ->
                steps += step
                if (step.isSaved) assertEquals(1, trader.rows.size)
            }

            trader.fill(order, price)

            val untilSaved = steps.takeWhile { !it.isSaved }
            assertEquals(Step(Step.BEGIN, done = false), steps.first())
            assertTrue(untilSaved.any { it.isRead } && untilSaved.any { it.isInsert })
        }
}
