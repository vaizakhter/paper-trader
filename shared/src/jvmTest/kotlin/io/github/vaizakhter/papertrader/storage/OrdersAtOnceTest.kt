package io.github.vaizakhter.papertrader.storage

import io.github.vaizakhter.papertrader.money.Price
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import java.util.concurrent.Callable
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** MT-8. */
internal class OrdersAtOnceTest : OrdersTest() {
    @Test
    fun `M-7 one key from four threads at once is one order with one result`() =
        runTest {
            val phone = newPhone()
            val ledger = fastLedger(phone)
            repeat(300) { round ->
                val order = if (round % 2 == 0) buy(usd(1_000)) else sell(usd(1_000))
                val prices = listOf(price, Price(price.cents + round), Price(4_000_000), price)

                val results = atOnce(prices.map { { ledger.save(order, it) } })

                assertEquals(1, results.toSet().size, "Round $round: $results")
            }
            val rows = orderRows(phone.database)
            assertEquals(300, rows.size)
            assertEquals(300, rows.map { it.id }.toSet().size)
            assertEquals(replay(rows), ledger.wallet.value)
            assertEquals(replay(rows), savedWallet(phone.database))
        }

    @Test
    fun `F-38 orders from many threads give the result of one after another`() =
        runTest {
            val seed = Random.nextLong()
            println("Seed of the orders at once: $seed")
            val random = Random(seed)
            val phone = newPhone()
            val ledger = fastLedger(phone)
            // Orders of up to $4,000.00 compete for the same $10,000.00.
            val orders =
                List(400) {
                    val amount = usd(random.nextLong(400, 400_000))
                    val order = if (random.nextBoolean()) buy(amount) else sell(amount)
                    order to Price(random.nextLong(4_000_000, 6_000_000))
                }
            val sent = List(8) { thread -> orders.filterIndexed { i, _ -> (i + thread) % 4 == 0 } }

            val results =
                atOnce(sent.map { { it.map { (order, price) -> ledger.save(order, price) } } })

            val resultOf = mutableMapOf<String, SaveResult>()
            sent.flatten().zip(results.flatten()).forEach { (sentOrder, result) ->
                val first = resultOf.getOrPut(sentOrder.first.id) { result }
                assertEquals(first, result, "Seed $seed")
            }
            val requests = orders.associateBy { it.first.id }
            val model = OrderModel()
            for (row in orderRows(phone.database)) {
                val (order, price) = requests.getValue(row.id)
                val reasons = model.reasons(order, price)
                val result = resultOf.getValue(row.id)
                if (reasons.isEmpty()) {
                    assertEquals(model.filledRow(order, price, phone.time), row, "Seed $seed")
                    assertTrue(result is SaveResult.Filled, "Seed $seed")
                } else {
                    assertTrue(row.reason in reasons, "Seed $seed: $row, not $reasons")
                    val reason = savedReasons.getValue(checkNotNull(row.reason))
                    assertEquals(SaveResult.NotFilled(reason), result, "Seed $seed")
                }
                model.add(row)
            }
            assertEquals(orders.size, model.rows.size)
            assertEquals(model.wallet, ledger.wallet.value)
            assertEquals(model.wallet, savedWallet(phone.database))
            assertEquals(0, phone.drivers.single().overlaps)
        }

    @Test
    fun `F-17 two equal orders with two keys at once are two orders`() =
        runTest {
            val phone = newPhone()
            val ledger = fastLedger(phone)

            atOnce(List(2) { { ledger.save(buy(usd(50_000)), price) } })

            assertEquals(
                listOf<Long?>(950_000, 900_000),
                orderRows(phone.database).map { it.usdAfter },
            )
        }

    private suspend fun fastLedger(phone: TestPhone): Ledger {
        val ledger = testLedger(phone)
        assertEquals(OpenResult.Ready, ledger.open())
        phone.drivers.single().saveFast()
        return ledger
    }

    private fun <T> atOnce(actions: List<suspend () -> T>): List<T> {
        val threads = Executors.newFixedThreadPool(actions.size)
        try {
            val start = CyclicBarrier(actions.size)
            val calls =
                actions.map { action ->
                    Callable {
                        start.await(20, TimeUnit.SECONDS)
                        runBlocking { action() }
                    }
                }
            return threads.invokeAll(calls, 20, TimeUnit.SECONDS).map { it.get() }
        } finally {
            threads.shutdownNow()
        }
    }
}

// The design allows synchronous=OFF in tests of sums and order. The ledger reads its settings back
// when it opens (F-39), so this comes after the opening.
internal fun TestDriver.saveFast() {
    execute(null, "PRAGMA synchronous = OFF", 0)
}
