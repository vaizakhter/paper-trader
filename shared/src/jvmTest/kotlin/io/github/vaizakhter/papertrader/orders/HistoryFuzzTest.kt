package io.github.vaizakhter.papertrader.orders

import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.orders.HistoryState.Empty
import io.github.vaizakhter.papertrader.orders.HistoryState.End
import io.github.vaizakhter.papertrader.orders.HistoryState.Failed
import io.github.vaizakhter.papertrader.orders.HistoryState.Loading
import io.github.vaizakhter.papertrader.orders.HistoryState.LoadingMore
import io.github.vaizakhter.papertrader.orders.HistoryState.MoreFailed
import io.github.vaizakhter.papertrader.orders.HistoryState.Ready
import io.github.vaizakhter.papertrader.storage.OpenResult
import io.github.vaizakhter.papertrader.storage.OrderFilter
import io.github.vaizakhter.papertrader.storage.OrderKind
import io.github.vaizakhter.papertrader.storage.OrderPage
import io.github.vaizakhter.papertrader.storage.OrderPages
import io.github.vaizakhter.papertrader.storage.SavedOrder
import io.github.vaizakhter.papertrader.storage.SqlLedger
import io.github.vaizakhter.papertrader.storage.TestFiles
import io.github.vaizakhter.papertrader.storage.TestPhone
import io.github.vaizakhter.papertrader.storage.btc
import io.github.vaizakhter.papertrader.storage.buy
import io.github.vaizakhter.papertrader.storage.ordersOf
import io.github.vaizakhter.papertrader.storage.saveFast
import io.github.vaizakhter.papertrader.storage.saveOrders
import io.github.vaizakhter.papertrader.storage.sell
import io.github.vaizakhter.papertrader.storage.usd
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.nio.file.Files
import java.sql.Connection
import java.sql.DriverManager
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlin.random.Random
import kotlin.reflect.KClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private const val ROUNDS = 4
private const val EVENTS = 120
private const val PAGE = 50

// Without this, a change of the chances below could stop reaching a state.
private val everyState =
    setOf(
        Loading::class,
        Empty::class,
        Ready::class,
        LoadingMore::class,
        MoreFailed::class,
        End::class,
        Failed::class,
    )

/** T-17. `SEED=<number>` runs the events of a printed seed again. */
internal class HistoryFuzzTest {
    @Test
    fun `F-33 F-40 to F-44 F-70 F-71 the rows equal the database after every random event`() =
        runTest {
            val seed = System.getenv("SEED")?.toLong() ?: Random.nextLong()
            println("Seed of the random history: $seed")
            val random = Random(seed)
            val seen = mutableSetOf<KClass<out HistoryState>>()
            var lateReplies = 0
            repeat(ROUNDS) { round ->
                val counts = listOf(0, 1, 49, 50, 51, 100, 101) + List(3) { random.nextInt(300) }
                for (count in counts) {
                    val folder = Files.createTempDirectory("history-fuzz").toFile()
                    val name = "Seed $seed, round $round, $count orders"
                    try {
                        RandomHistory(this, TestPhone(folder), random, name).use {
                            it.start(count)
                            it.play()
                            seen += it.seen
                            lateReplies += it.lateReplies
                        }
                    } finally {
                        folder.deleteRecursively()
                    }
                }
            }
            assertEquals(everyState, seen)
            assertTrue(lateReplies > 0)
        }
}

private class Load(
    val filter: OrderFilter,
    val before: Long?,
) {
    var matching = emptyList<SavedOrder>()
    var hasAnyOrder = false
    var reply: Continuation<Boolean>? = null
}

private class SlowPages(
    private val ledger: OrderPages,
    private val random: Random,
    private val read: (Load) -> Unit,
) : OrderPages {
    val loads = mutableListOf<Load>()

    override suspend fun page(
        filter: OrderFilter,
        before: Long?,
    ): OrderPage? {
        val load = Load(filter, before)
        loads += load
        val isReadFirst = random.nextBoolean()
        val early = if (isReadFirst) readNow(load) else null
        // This wait cannot be cancelled, so a late reply really arrives (F-44).
        val isOk = suspendCoroutine { load.reply = it }
        return when {
            !isOk -> null
            isReadFirst -> early
            else -> readNow(load)
        }
    }

    private suspend fun readNow(load: Load): OrderPage? {
        read(load)
        return ledger.page(load.filter, load.before)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
private class RandomHistory(
    private val test: TestScope,
    private val phone: TestPhone,
    private val random: Random,
    private val name: String,
) : AutoCloseable {
    val seen = mutableSetOf<KClass<out HistoryState>>()
    var lateReplies = 0
        private set

    private val ledger =
        phone.run {
            dispatcher = StandardTestDispatcher(test.testScheduler)
            SqlLedger(TestFiles(this), clock, dispatcher)
        }
    private val pages =
        SlowPages(ledger, random) { load ->
            load.matching =
                saved(load.filter).filter { load.before == null || it.number < load.before }
            load.hasAnyOrder = saved(OrderFilter.All).isNotEmpty()
        }
    private val history = OrderHistory(pages, test.backgroundScope)
    private var connection: Connection? = null
    private val events = mutableListOf<String>()

    // What SM-7 and F-41 to F-44 say that must be there now.
    private var filter = OrderFilter.All
    private var expected: HistoryState = Loading
    private val asked = mutableListOf<Pair<OrderFilter, Long?>>()

    // The spec does not say if `Empty` changes when the first order of all does not match.
    private var isEmptyUnclear = false

    suspend fun start(count: Int) {
        val kinds = OrderKind.entries.shuffled(random).take(random.nextInt(1, 5))
        var hasBtc = false
        val orders =
            List(count) {
                val kind = kinds.random(random)
                hasBtc = hasBtc || kind == OrderKind.FilledBuy
                if (kind == OrderKind.FilledSell && !hasBtc) OrderKind.RefusedSell else kind
            }
        saveOrders(phone, orders)
        assertEquals(OpenResult.Ready, ledger.open())
        phone.drivers.last().saveFast()
        event("open") {
            history.open()
            restart()
        }
    }

    suspend fun play() {
        repeat(EVENTS) {
            when (random.nextInt(100)) {
                in 0..24 -> saveOrder()
                in 25..49 -> scroll()
                in 50..74 -> replyNow(isOk = random.nextInt(4) > 0)
                in 75..82 -> replyLate()
                in 83..87 -> choose()
                in 88..95 -> retry()
                in 96..97 -> startOver()
                98 -> openAgain()
                else -> startFresh()
            }
        }
        showEverything()
    }

    override fun close() {
        connection?.close()
        phone.closeApp()
    }

    private suspend fun saveOrder() {
        val request =
            when (OrderKind.entries.random(random)) {
                OrderKind.FilledBuy -> buy(usd(random.nextLong(500, 1_000))) to PRICE
                OrderKind.FilledSell -> sell(btc(10_000)) to PRICE
                OrderKind.RefusedBuy -> buy(usd(499)) to PRICE
                OrderKind.RefusedSell -> sell(btc(10_000)) to null
            }
        ledger.save(request.first, request.second)
        val order = assertNotNull(ledger.find(request.first.id))
        event("order ${order.number}") {
            history.orderSaved(order)
            if (order in saved(filter)) addOnTop(order) else isEmptyUnclear = true
        }
    }

    private fun addOnTop(order: SavedOrder) {
        when (val now = expected) {
            Loading, Failed -> restart()
            is Empty -> expected = End(listOf(order))
            is Ready -> expected = Ready(listOf(order) + now.orders)
            is LoadingMore -> expected = LoadingMore(listOf(order) + now.orders)
            is MoreFailed -> expected = MoreFailed(listOf(order) + now.orders)
            is End -> expected = End(listOf(order) + now.orders)
        }
    }

    private fun scroll() {
        val left = random.nextInt(21)
        event("$left rows left") {
            repeat(random.nextInt(1, 3)) { history.rowsLeftBelow(left) }
            val now = expected
            if (left <= 10 && now is Ready) loadMore(now.orders)
        }
    }

    private fun retry() {
        event("retry") {
            repeat(random.nextInt(1, 3)) { history.retry() }
            val now = expected
            if (now is MoreFailed) loadMore(now.orders)
            if (now is Failed) restart()
        }
    }

    private fun replyNow(isOk: Boolean) {
        val load = pages.loads.last()
        if (load.reply == null) return
        event(if (isOk) "page below ${load.before}" else "failure below ${load.before}") {
            reply(load, isOk)
            test.runCurrent()
            val page = load.matching.take(PAGE)
            val rows = rowsOf(expected) + page
            expected =
                when {
                    !isOk && load.before == null -> Failed
                    !isOk -> MoreFailed(rowsOf(expected))
                    rows.isEmpty() -> Empty(load.hasAnyOrder)
                    load.matching.size > PAGE -> Ready(rows)
                    else -> End(rows)
                }
        }
    }

    private fun replyLate() {
        val load =
            pages.loads
                .dropLast(1)
                .filter { it.reply != null }
                .randomOrNull(random) ?: return
        lateReplies++
        event("late reply below ${load.before} of ${load.filter}") {
            reply(load, isOk = random.nextInt(4) > 0)
        }
    }

    private fun reply(
        load: Load,
        isOk: Boolean,
    ) {
        val reply = assertNotNull(load.reply)
        load.reply = null
        reply.resume(isOk)
    }

    private fun choose() {
        val other = OrderFilter.entries.filter { it != filter }.random(random)
        event("choose $other") {
            history.choose(other)
            filter = other
            restart()
        }
    }

    private fun startOver() {
        event("start over") {
            history.startOver()
            restart()
        }
    }

    private fun openAgain() {
        event("open again") {
            history.open()
            filter = OrderFilter.All
            restart()
        }
    }

    private suspend fun startFresh() {
        // The open connection stays with the file that moves away.
        connection?.close()
        connection = null
        assertEquals(OpenResult.Ready, ledger.startFresh())
        phone.drivers.last().saveFast()
        event("start fresh") {
            history.startOver()
            restart()
        }
    }

    private fun restart() {
        expected = Loading
        isEmptyUnclear = false
        asked += filter to null
    }

    private fun loadMore(rows: List<SavedOrder>) {
        expected = LoadingMore(rows)
        asked += filter to rows.last().number
    }

    private fun showEverything() {
        while (expected !is End && expected !is Empty) {
            replyNow(isOk = true)
            retry()
            event("the last rows") {
                history.rowsLeftBelow(0)
                (expected as? Ready)?.let { loadMore(it.orders) }
            }
        }
        assertEquals(saved(filter), rowsOf(history.state.value), "$name, at the end")
    }

    private fun event(
        what: String,
        action: () -> Unit,
    ) {
        events += what
        action()
        test.runCurrent()
        check()
    }

    private fun check() {
        val case = "$name, after ${events.size} events: ${events.takeLast(8)}"
        val state = history.state.value
        seen += state::class
        val rows = rowsOf(state)
        val all = saved(filter)
        val last = rows.lastOrNull()
        val fromTheTop = if (last == null) rows else all.filter { it.number >= last.number }
        assertEquals(fromTheTop.map { it.number }, rows.map { it.number }, case)
        assertEquals(fromTheTop, rows, case)
        when (state) {
            Loading, Failed -> Unit
            is Empty, is End -> assertEquals(all.size, rows.size, case)
            is Ready, is LoadingMore, is MoreFailed -> assertTrue(rows.size < all.size, case)
        }
        if (isEmptyUnclear && expected is Empty) {
            assertTrue(state is Empty, "$case: $state")
        } else {
            assertEquals(expected, state, case)
        }
        assertEquals(filter, history.filter.value, case)
        assertEquals(asked, pages.loads.map { it.filter to it.before }, case)
    }

    private fun rowsOf(state: HistoryState): List<SavedOrder> =
        when (state) {
            Loading, Failed, is Empty -> emptyList()
            is Ready -> state.orders
            is LoadingMore -> state.orders
            is MoreFailed -> state.orders
            is End -> state.orders
        }

    private fun saved(filter: OrderFilter): List<SavedOrder> {
        val open =
            connection
                ?: DriverManager
                    .getConnection("jdbc:sqlite:${phone.database.path}")
                    .also { connection = it }
        return open.createStatement().use { it.ordersOf(filter) }
    }

    private companion object {
        val PRICE = Price(5_107_505)
    }
}
