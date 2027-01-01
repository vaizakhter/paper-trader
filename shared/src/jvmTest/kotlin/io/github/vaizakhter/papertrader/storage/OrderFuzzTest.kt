package io.github.vaizakhter.papertrader.storage

import io.github.vaizakhter.papertrader.money.Amount
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Side
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.rules.Timeout
import java.io.File
import java.math.BigInteger
import java.nio.file.Files
import java.sql.DriverManager
import java.sql.SQLException
import kotlin.random.Random
import kotlin.random.nextInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

private val long = System.getenv("LONG_TESTS") == "true"

// About 35 of these orders open the database again, and TestPhone stops at 100.
private const val ORDERS_FOR_EACH_USER = 2_500

/** MT-3. `SEED=<number>` runs the orders of a printed seed again. */
internal class OrderFuzzTest {
    @get:Rule
    val timeLimit: Timeout = Timeout.seconds(if (long) 3_600 else 60)

    @Test
    fun `M-1 to M-7 hold after every one of many random orders`() {
        val users = (if (long) 1_000_000 else 50_000) / ORDERS_FOR_EACH_USER
        val seed = System.getenv("SEED")?.toLong() ?: Random.nextLong()
        println("Seed of the random orders: $seed")
        val random = Random(seed)
        val seen = mutableSetOf<String?>()
        repeat(users) { user ->
            val folder = Files.createTempDirectory("order-fuzz").toFile()
            try {
                RandomUser(TestPhone(folder), random, "Seed $seed, user $user").use {
                    runBlocking { it.trade() }
                    seen += it.model.rows.map { row -> row.reason }
                }
            } finally {
                folder.deleteRecursively()
            }
        }
        assertEquals(savedReasons.keys + null, seen)
    }
}

private class RandomUser(
    private val phone: TestPhone,
    private val random: Random,
    private val name: String,
) : AutoCloseable {
    val model = OrderModel()
    private val trader = Trader(phone)
    private val ledger = trader.ledger
    private val sent = mutableListOf<Pair<OrderRequest, SaveResult>>()
    private var price = Price(5_107_505)
    private var fault: Fault? = null
    private var case = name

    private val connection by lazy {
        DriverManager.getConnection("jdbc:sqlite:${File(phone.folder, DATABASE_NAME).path}")
    }
    private val newest by lazy {
        connection.prepareStatement(
            "SELECT $ORDER_COLUMNS, (SELECT count(*) FROM orders) FROM orders " +
                "ORDER BY number DESC LIMIT 1",
        )
    }
    private val balances by lazy { connection.prepareStatement("SELECT * FROM wallet") }

    suspend fun trade() {
        trader.files.onStep = { fault?.at(it) }
        open()
        repeat(ORDERS_FOR_EACH_USER) { index ->
            case = "$name, order $index"
            phone.time += random.nextInt(-60_000..120_000).milliseconds
            price = nextPrice()
            when (random.nextInt(100)) {
                in 0..9 -> sendAgain()
                in 10..14 -> sendChanged()
                in 15..18 -> sendWithFault()
                in 19..23 -> sendNew(price = null)
                else -> sendNew(price)
            }
            checkBalances()
        }
        case = "$name, at the end"
        assertEquals(model.rows, orderRows(phone.database), case)
        assertEquals(model.wallet, replay(model.rows), case)
        phone.closeApp()
        open()
        checkBalances()
    }

    override fun close() {
        connection.close()
        phone.closeApp()
    }

    private suspend fun open() {
        assertEquals(OpenResult.Ready, ledger.open(), case)
        phone.drivers.last().saveFast()
    }

    private suspend fun sendNew(price: Price?) {
        val order = randomOrder()
        val reasons = model.reasons(order, price)

        val result = ledger.save(order, price)

        val row = newRow()
        if (reasons.isEmpty()) {
            assertEquals(model.filledRow(order, checkNotNull(price), phone.time), row, case)
            assertTrue(result is SaveResult.Filled, "$case: $result")
        } else {
            val refused = (result as? SaveResult.NotFilled)?.reason
            val reason = savedReasons.entries.find { it.value == refused }?.key
            assertTrue(reason in reasons, "$case: $order at $price gives $result, not $reasons")
            assertEquals(refusedRow(order, checkNotNull(reason), phone.time), row, case)
        }
        model.add(checkNotNull(row))
        sent += order to result
    }

    private suspend fun sendAgain() {
        val (order, first) = sent.randomOrNull(random) ?: return
        val newPrice = if (random.nextInt(3) == 0) null else price

        assertEquals(first, ledger.save(order, newPrice), case)

        assertEquals(null, newRow(), case)
    }

    private suspend fun sendChanged() {
        val (order, _) = sent.randomOrNull(random) ?: return
        val (_, asked) = askedFor(order.amount)
        val changed =
            when (random.nextInt(3)) {
                0 -> order.copy(side = Side.entries.first { it != order.side })
                1 -> order.copy(amount = amountLike(order.amount, if (asked > 1) asked - 1 else 2))
                else -> order.copy(amount = otherUnit(order.amount))
            }
        val newPrice = if (random.nextInt(3) == 0) null else price

        val result = ledger.save(changed, newPrice)

        assertEquals(SaveResult.NotFilled(Reason.SaveFailed), result, case)
        assertEquals(null, newRow(), case)
    }

    private suspend fun sendWithFault() {
        val order = randomOrder()
        val reasons = model.reasons(order, price)
        val planned = Fault(FaultKind.entries.random(random), random.nextInt(16))
        case += ", $planned"
        fault = planned

        val result = ledger.save(order, price)

        fault = null
        val row = newRow()
        when (row?.status) {
            "filled" -> {
                assertEquals(emptySet(), reasons, case)
                assertEquals(model.filledRow(order, price, phone.time), row, case)
                val known = result is SaveResult.Filled || result == SaveResult.Unknown
                assertTrue(known, "$case: $result")
            }

            "not_filled" -> {
                val reason = checkNotNull(row.reason)
                assertTrue(reason == "save_failed" || reason in reasons, "$case: $row")
                assertEquals(refusedRow(order, reason, phone.time), row, case)
                assertEquals(SaveResult.NotFilled(savedReasons.getValue(reason)), result, case)
            }

            else -> {
                assertTrue(result !is SaveResult.Filled, "$case: $result")
            }
        }
        if (!planned.happened || !planned.kind.hidesTheResult) {
            assertTrue(result != SaveResult.Unknown, case)
        }
        row?.let { model.add(it) }
        if (row != null && result != SaveResult.Unknown) sent += order to result
        // Nothing can trade after an unknown result until the database opens again (SM-1, SM-5).
        if (result == SaveResult.Unknown) open()
    }

    private fun newRow(): OrderRow? =
        newest.executeQuery().use {
            if (!it.next()) return null
            val added = it.getInt(13) - model.rows.size
            assertTrue(added in 0..1, "$case: $added new rows")
            if (added == 1) orderRow(it) else null
        }

    private fun checkBalances() {
        balances.executeQuery().use {
            assertTrue(it.next(), case)
            val saved = listOf(it.getLong("usd"), it.getLong("btc"))
            val savedPrice = it.getObject("last_price") as Number?
            val expected = model.wallet
            assertTrue(saved.all { balance -> balance >= 0 }, case)
            assertEquals(listOf(expected.usd.value, expected.btc.value), saved, case)
            assertEquals(expected.lastPrice?.price?.cents, savedPrice?.toLong(), case)
        }
        assertEquals(model.wallet, ledger.wallet.value, case)
    }

    private fun nextPrice(): Price {
        val thousandths =
            if (random.nextInt(5) == 0) random.nextLong(500, 2_001) else random.nextLong(990, 1_011)
        return Price((price.cents * thousandths / 1_000).coerceIn(100, 100_000_000_000))
    }

    private fun randomOrder(): OrderRequest {
        val side = Side.entries.random(random)
        val like = if (random.nextBoolean()) usd(1) else btc(1)
        val most = mostFor(side, like)
        val whole =
            when (side) {
                Side.Buy -> usd(model.wallet.usd.value)
                Side.Sell -> btc(model.wallet.btc.value)
            }
        return when (random.nextInt(20)) {
            in 0..10 -> {
                order(side, amountLike(like, share(most)))
            }

            in 11..12 -> {
                if (askedFor(whole).second > 0) {
                    order(side, whole, wholeBalance = true)
                } else {
                    order(side, amountLike(like, 1))
                }
            }

            in 13..14 -> {
                order(side, amountLike(like, nearby(most)))
            }

            in 15..16 -> {
                order(side, amountLike(like, nearby(worthOf(500, like))))
            }

            17 -> {
                order(side, amountLike(like, random.nextLong(1, 4)))
            }

            18 -> {
                order(side, amountLike(like, nearby(largestSum(like))))
            }

            else -> {
                order(side, amountLike(like, random.nextLong(Long.MAX_VALUE / 2, Long.MAX_VALUE)))
            }
        }
    }

    private fun mostFor(
        side: Side,
        like: Amount,
    ): Long =
        when (side) {
            Side.Buy -> {
                worthOf(model.wallet.usd.value, like)
            }

            Side.Sell -> {
                when (like) {
                    is Amount.Usd -> scaled(model.wallet.btc.value, price.cents, 100_000_000)
                    is Amount.Btc -> model.wallet.btc.value
                }
            }
        }

    private fun worthOf(
        cents: Long,
        like: Amount,
    ): Long =
        when (like) {
            is Amount.Usd -> cents
            is Amount.Btc -> scaled(cents, 100_000_000, price.cents)
        }

    private fun largestSum(like: Amount): Long =
        when (like) {
            is Amount.Usd -> Long.MAX_VALUE / 100_000_000
            is Amount.Btc -> Long.MAX_VALUE / price.cents
        }

    private fun share(most: Long) = scaled(most, random.nextLong(1_001), 1_000)

    private fun nearby(limit: Long) = limit + random.nextLong(-1, 2)

    private fun scaled(
        amount: Long,
        times: Long,
        dividedBy: Long,
    ): Long =
        (BigInteger.valueOf(amount) * BigInteger.valueOf(times) / BigInteger.valueOf(dividedBy))
            .min(BigInteger.valueOf(Long.MAX_VALUE - 1))
            .toLong()

    private fun amountLike(
        like: Amount,
        value: Long,
    ): Amount =
        when (like) {
            is Amount.Usd -> usd(value.coerceAtLeast(1))
            is Amount.Btc -> btc(value.coerceAtLeast(1))
        }

    private fun otherUnit(amount: Amount): Amount =
        when (amount) {
            is Amount.Usd -> btc(amount.cents.value)
            is Amount.Btc -> usd(amount.satoshis.value)
        }
}

private enum class FaultKind(
    val hidesTheResult: Boolean,
) {
    OneStep(hidesTheResult = false),
    AfterTheCommit(hidesTheResult = false),
    EveryStepFrom(hidesTheResult = true),
    ReadsAfterOneStep(hidesTheResult = true),
}

private data class Fault(
    val kind: FaultKind,
    val from: Int,
) {
    private var index = 0
    var happened = false
        private set

    fun at(step: Step) {
        val now = index++
        val fails =
            when (kind) {
                FaultKind.OneStep -> now == from
                FaultKind.AfterTheCommit -> !happened && step.isSaved
                FaultKind.EveryStepFrom -> now >= from
                FaultKind.ReadsAfterOneStep -> now == from || (happened && step.isRead)
            }
        if (fails) {
            happened = true
            throw SQLException("The disk fails in this test")
        }
    }
}
