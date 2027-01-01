package io.github.vaizakhter.papertrader.chart

import io.github.vaizakhter.papertrader.chart.OlderEvent.NearStart
import io.github.vaizakhter.papertrader.chart.OlderEvent.PageFailed
import io.github.vaizakhter.papertrader.chart.OlderEvent.PageLast
import io.github.vaizakhter.papertrader.chart.OlderEvent.PageOk
import io.github.vaizakhter.papertrader.chart.OlderEvent.Reset
import io.github.vaizakhter.papertrader.chart.OlderEvent.Retry
import io.github.vaizakhter.papertrader.chart.OlderState.End
import io.github.vaizakhter.papertrader.chart.OlderState.Failed
import io.github.vaizakhter.papertrader.chart.OlderState.Idle
import io.github.vaizakhter.papertrader.chart.OlderState.Loading
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val STEP = 15 * 60_000L

class OlderCandlesTest {
    /** Binance with a number of candles, the newest of them at [newest] steps. */
    private class History(
        val size: Int,
        var newest: Int = size - 1,
    ) {
        fun reply(address: String): String {
            val end = address.substringAfter("endTime=", "").toLongOrNull()
            val last = if (end == null) newest else ((end - CHART_START).floorDiv(STEP)).toInt()
            val first = maxOf(last - 299, newest - size + 1)
            return text(first..last)
        }

        fun candles(
            from: Int,
            to: Int = newest,
        ) = parsedCandles(text(from..to), "15m")

        // Row by row, so that a candle is the same in every reply.
        private fun text(steps: IntRange) =
            steps.joinToString(",", "[", "]") { step ->
                val row =
                    klinesText(
                        1,
                        start = CHART_START + step * STEP,
                        firstPrice =
                            5_000_000L + step,
                    )
                row.drop(1).dropLast(1)
            }
    }

    private val ChartSetup.pages get() = source.addresses.filter { "endTime" in it }

    private fun ChartSetup.open(history: History) {
        source.onGet = { address, _ -> CandleReply.Ok(history.reply(address)) }
        chart.show()
        runCurrent()
        price.connect()
        assertEquals(ChartState.Ready, chart.state.value)
    }

    private fun ChartSetup.lookAt(index: Int) {
        chart.showsFrom(chart.candles.value[index].start)
        runCurrent()
    }

    @Test
    fun `SM-8 every cell of the table`() {
        val events = listOf(NearStart, PageOk, PageLast, PageFailed, Retry, Reset)
        val table =
            mapOf(
                Idle to listOf(Loading, Idle, Idle, Idle, Idle, Idle),
                Loading to listOf(Loading, Idle, End, Failed, Loading, Idle),
                Failed to listOf(Failed, Failed, Failed, Failed, Loading, Idle),
                End to listOf(End, End, End, End, End, Idle),
            )
        for ((state, row) in table) {
            assertEquals(row, events.map { nextOlder(state, it) }, "$state")
        }
    }

    @Test
    fun `C-41 fewer than 50 candles to the left load one page before the oldest`() =
        chartTest {
            val history = History(1_000)
            open(history)
            lookAt(50)
            assertTrue(pages.isEmpty())

            lookAt(49)

            val oldest = CHART_START + 700 * STEP
            val page = "https://data-api.binance.vision/api/v3/klines?symbol=BTCUSDT"
            assertEquals(listOf("$page&interval=15m&limit=300&endTime=${oldest - 1}"), pages)
            assertEquals(history.candles(400), chart.candles.value)
            assertEquals(Idle, chart.older.value)
        }

    @Test
    fun `C-41 one page at a time`() =
        chartTest {
            open(History(1_000))
            source.onGet = { _, _ -> awaitCancellation() }

            repeat(3) { lookAt(it) }

            assertEquals(1, pages.size)
            assertEquals(Loading, chart.older.value)
        }

    @Test
    fun `C-41 pages go on while the screen stays near the start`() =
        chartTest {
            val history = History(1_000)
            open(history)
            chart.showsFrom(history.candles(150).first().start)
            runCurrent()

            assertEquals(2, pages.size)
            assertEquals(history.candles(100), chart.candles.value)
        }

    @Test
    fun `C-41 nothing older loads before the chart is Ready and then it does`() =
        chartTest {
            val history = History(1_000)
            store.saved["15m"] = SavedCandles(clock.time, history.candles(700))
            source.onGet = { _, _ -> CandleReply.Failed }
            chart.show()
            runCurrent()
            lookAt(0)
            assertTrue(pages.isEmpty())

            source.onGet = { address, _ -> CandleReply.Ok(history.reply(address)) }
            chart.retry()
            runCurrent()

            assertEquals(1, pages.size)
        }

    @Test
    fun `SM-8 a short page and an empty page are the last ones`() {
        for ((size, pagesSent) in listOf(350 to 1, 600 to 2)) {
            chartTest {
                val history = History(size)
                open(history)
                lookAt(0)
                lookAt(0)
                lookAt(0)

                assertEquals(End, chart.older.value, "$size")
                assertEquals(pagesSent, pages.size, "$size")
                assertEquals(history.candles(0), chart.candles.value, "$size")
            }
        }
    }

    @Test
    fun `C-41 C-14 bad pages are refused whole and Retry asks again`() {
        val history = History(1_000)
        val oldest = CHART_START + 700 * STEP
        val bad =
            mapOf(
                "unreadable" to CandleReply.Ok("[["),
                "at the oldest" to CandleReply.Ok(klinesText(2, start = oldest - STEP)),
                "after the oldest" to CandleReply.Ok(klinesText(300, start = oldest)),
                "failed" to CandleReply.Failed,
                "503" to CandleReply.Refused(503, null),
            )
        for ((name, reply) in bad) {
            chartTest {
                open(history)
                source.onGet = { _, _ -> reply }
                lookAt(0)
                assertEquals(Failed, chart.older.value, name)
                assertEquals(history.candles(700), chart.candles.value, name)
                assertEquals(ChartState.Ready, chart.state.value, name)
                lookAt(0)
                pass(1.minutes)
                assertEquals(1, pages.size, name)

                source.onGet = { address, _ -> CandleReply.Ok(history.reply(address)) }
                chart.retryOlder()
                runCurrent()

                assertEquals(pages[0], pages[1], name)
                assertEquals(history.candles(400).size, chart.candles.value.size, name)
            }
        }
    }

    @Test
    fun `C-41 a page slower than 10 seconds fails`() =
        chartTest {
            open(History(1_000))
            source.onGet = { _, _ -> awaitCancellation() }
            lookAt(0)

            pass(9_999.milliseconds)
            assertEquals(Loading, chart.older.value)
            pass(1.milliseconds)
            assertEquals(Failed, chart.older.value)
        }

    @Test
    fun `L-20 a 429 for a page waits and then asks again`() =
        chartTest {
            val history = History(1_000)
            open(history)
            source.onGet = { address, number ->
                if (number == 2) {
                    CandleReply.Refused(429, 5.seconds)
                } else {
                    CandleReply.Ok(history.reply(address))
                }
            }

            lookAt(0)
            assertEquals(5.seconds, price.live.waitLeft())
            pass(4_999.milliseconds)
            assertEquals(1, pages.size)
            assertEquals(Loading, chart.older.value)
            pass(1.milliseconds)

            assertEquals(2, pages.size)
            assertEquals(history.candles(400), chart.candles.value)
        }

    @Test
    fun `L-21 failed pages count for the host of the candles`() =
        chartTest {
            open(History(1_000))
            source.onGet = { _, _ -> CandleReply.Failed }
            lookAt(0)
            repeat(3) {
                chart.retryOlder()
                runCurrent()
            }

            assertEquals(4, pages.size)
            assertTrue(pages.take(3).all { "data-api.binance.vision" in it }, "$pages")
            assertTrue("https://api.binance.com" in pages.last(), "$pages")
        }

    @Test
    fun `C-12 C-13 SM-8 leaving or a new interval drops the page that is loading`() {
        for (leave in listOf(true, false)) {
            chartTest {
                val history = History(1_000)
                open(history)
                source.onGet = { address, number ->
                    if (number == 2) {
                        try {
                            awaitCancellation()
                        } catch (_: CancellationException) {
                            CandleReply.Ok(history.reply(address))
                        }
                    } else {
                        CandleReply.Ok(klinesText(3, if ("1h" in address) 60 else 15))
                    }
                }
                lookAt(0)
                assertEquals(Loading, chart.older.value)

                if (leave) chart.hide() else chart.changeInterval("1h")
                runCurrent()

                assertEquals(Idle, chart.older.value, "leave $leave")
                assertEquals(if (leave) 300 else 3, chart.candles.value.size, "leave $leave")
            }
        }
    }

    @Test
    fun `C-43 going to background keeps the older pages and a new interval drops them`() =
        chartTest {
            val history = History(600)
            open(history)
            lookAt(0)
            chart.hide()
            runCurrent()
            assertEquals(600, chart.candles.value.size)
            chart.show()
            runCurrent()
            assertEquals(history.candles(0), chart.candles.value)

            source.onGet = { _, _ -> CandleReply.Ok(klinesText(3, 60)) }
            chart.changeInterval("1h")
            runCurrent()

            assertEquals(3, chart.candles.value.size)
            assertEquals(1, pages.size)
        }

    @Test
    fun `C-42 a fetch that overlaps or follows keeps the older pages and a hole drops them`() {
        // With 600 candles, the newest is number 599, and a reply has 300 candles.
        for ((later, keeps) in listOf(0 to true, 5 to true, 300 to true, 301 to false)) {
            chartTest {
                val history = History(600)
                open(history)
                lookAt(0)
                assertEquals(600, chart.candles.value.size)
                price.send(
                    chart.candles.value
                        .last()
                        .copy(finished = true),
                )
                history.newest += later

                price.sendReload()

                assertEquals(ChartState.Ready, chart.state.value, "$later")
                val first = if (keeps) 0 else history.newest - 299
                assertEquals(
                    history.candles(first).map { it.start },
                    chart.candles.value.map { it.start },
                    "$later later",
                )
                assertEquals(Idle, chart.older.value, "$later later")
            }
        }
    }

    // 3.7 rule 1: the closing values of an unfinished candle are not known.
    @Test
    fun `C-42 3-7 a fetch right after an unfinished candle drops the older ones`() =
        chartTest {
            val history = History(600)
            open(history)
            lookAt(0)
            history.newest += 300

            price.sendReload()

            assertEquals(history.candles(600), chart.candles.value)
        }

    @Test
    fun `C-3 C-43 older pages are not saved`() =
        chartTest {
            val history = History(1_000)
            open(history)
            lookAt(0)
            price.sendReload()

            assertEquals(600, chart.candles.value.size)
            assertEquals(history.candles(700), store.saved["15m"]?.candles)
        }

    @Test
    fun `C-43 loading stops at 3000 candles and live ones are still added`() =
        chartTest {
            val history = History(5_000)
            open(history)
            val final =
                chart.candles.value
                    .last()
                    .copy(finished = true)
            val next = final.copy(start = final.start + 15.minutes, finished = false)
            price.send(final)
            price.send(next)
            assertEquals(301, chart.candles.value.size)
            repeat(9) { lookAt(0) }
            assertEquals(End, chart.older.value)
            repeat(3) { lookAt(0) }

            assertEquals(3_000, chart.candles.value.size)
            assertEquals(End, chart.older.value)
            assertEquals(9, pages.size)
            assertEquals(
                history.candles(2_001).map {
                    it.start
                } + next.start,
                chart.candles.value.map { it.start },
            )

            price.send(next.copy(finished = true))
            price.send(next.copy(start = next.start + 15.minutes))
            assertEquals(3_001, chart.candles.value.size)
        }

    @Test
    fun `C-43 no page is asked when live candles brought the chart to 3000`() =
        chartTest {
            store.saved["15m"] = SavedCandles(clock.time, History(3_000).candles(0))
            open(History(3_000))
            lookAt(0)

            assertEquals(3_000, chart.candles.value.size)
            assertTrue(pages.isEmpty())
        }

    @Test
    fun `SM-8 C-42 dropped older pages can be loaded again after the end`() =
        chartTest {
            val history = History(350)
            open(history)
            lookAt(0)
            assertEquals(End, chart.older.value)
            price.send(
                chart.candles.value
                    .last()
                    .copy(finished = true),
            )
            history.newest += 301

            price.sendReload()

            assertEquals(300, chart.candles.value.size)
            assertEquals(Idle, chart.older.value)
            lookAt(0)
            assertEquals(2, pages.size)
        }

    @Test
    fun `C-12 a cancelled page that ends late with an error does not fail the new one`() =
        chartTest {
            val history = History(1_000)
            open(history)
            source.onGet = { address, number ->
                when (number) {
                    2 -> {
                        try {
                            awaitCancellation()
                        } finally {
                            withContext(NonCancellable) { delay(1.seconds) }
                            error("late")
                        }
                    }

                    3 -> {
                        CandleReply.Ok(history.reply(address))
                    }

                    else -> {
                        awaitCancellation()
                    }
                }
            }
            lookAt(0)
            chart.hide()
            runCurrent()
            chart.show()
            runCurrent()
            assertEquals(2, pages.size)
            assertEquals(Loading, chart.older.value)

            pass(2.seconds)

            assertEquals(Loading, chart.older.value)
        }

    @Test
    fun `C-41 a page that loads during a normal fetch repeats no candle`() {
        // How many candles the normal reply is behind or ahead, and what the chart shows at the end.
        for ((moved, first) in listOf(-1 to 400, 0 to 400, 1 to 400, 301 to 1_001)) {
            chartTest {
                val history = History(1_000)
                open(history)
                price.send(
                    chart.candles.value
                        .last()
                        .copy(finished = true),
                )
                val page = CompletableDeferred<Unit>()
                source.onGet = { address, _ ->
                    if ("endTime" in address) page.await()
                    CandleReply.Ok(history.reply(address))
                }
                lookAt(0)
                history.newest += moved
                price.sendReload()
                assertEquals(ChartState.Ready, chart.state.value, "$moved")

                page.complete(Unit)
                runCurrent()

                val last = maxOf(999, history.newest)
                assertEquals(
                    history.candles(first, last).map { it.start },
                    chart.candles.value.map { it.start },
                    "$moved",
                )
                assertEquals(Idle, chart.older.value, "$moved")
            }
        }
    }

    private fun ChartSetup.retryPages(times: Int) =
        repeat(times) {
            chart.retryOlder()
            runCurrent()
        }

    private fun hosts(addresses: List<String>) = addresses.map { "https://api.binance.com" in it }

    @Test
    fun `L-21 a page that failed on the old host does not count for the new one`() =
        chartTest {
            open(History(1_000))
            val page = source.hold(2)
            source.onGet = { _, _ -> CandleReply.Failed }
            lookAt(0)
            price.switchHost()
            page.complete(CandleReply.Failed)
            runCurrent()
            assertEquals(Failed, chart.older.value)

            retryPages(4)

            assertEquals(listOf(false, true, true, true, false), hosts(pages))
        }

    @Test
    fun `L-21 a good page of the old host does not clear failures of the new one`() =
        chartTest {
            val history = History(1_000)
            open(history)
            val page = source.hold(2)
            source.onGet = { _, _ -> CandleReply.Failed }
            lookAt(0)
            price.switchHost()
            price.sendReload()
            chart.retry()
            runCurrent()
            page.complete(CandleReply.Ok(history.reply(pages[0])))
            runCurrent()
            assertEquals(600, chart.candles.value.size)

            repeat(2) {
                chart.retry()
                runCurrent()
            }

            val fetches = source.addresses.filter { "endTime" !in it }
            assertEquals(listOf(false, true, true, true, false), hosts(fetches))
        }

    @Test
    fun `L-21 a normal fetch of the old host does not count for the new one`() =
        chartTest {
            open(History(1_000))
            val fetch = source.hold(3)
            source.onGet = { _, _ -> CandleReply.Failed }
            lookAt(0)
            price.sendReload()
            retryPages(2)
            fetch.complete(CandleReply.Failed)
            runCurrent()

            retryPages(3)

            assertEquals(listOf(false, false, false, true, true, true), hosts(pages))
        }

    @Test
    fun `L-21 a good page clears the failures before it`() =
        chartTest {
            val history = History(1_000)
            open(history)
            source.onGet = { _, number ->
                if (number == 4) CandleReply.Ok(history.reply(pages.last())) else CandleReply.Failed
            }
            lookAt(0)
            retryPages(2)
            assertEquals(Idle, chart.older.value)
            lookAt(0)
            retryPages(2)

            assertEquals(List(6) { false }, hosts(pages))
        }

    @Test
    fun `C-43 Retry asks for no page when a live candle brought the chart to 3000`() =
        chartTest {
            val history = History(2_999)
            store.saved["15m"] = SavedCandles(clock.time, history.candles(0))
            open(history)
            source.onGet = { _, _ -> CandleReply.Failed }
            lookAt(0)
            val final =
                chart.candles.value
                    .last()
                    .copy(finished = true)
            price.send(final)
            price.send(final.copy(start = final.start + 15.minutes, finished = false))
            assertEquals(3_000, chart.candles.value.size)

            retryPages(1)

            assertEquals(1, pages.size)
            assertEquals(End, chart.older.value)
        }

    @Test
    fun `SM-8 leaving keeps the end and a failure`() {
        for ((size, state) in listOf(350 to End, 1_000 to Failed)) {
            chartTest {
                val history = History(size)
                open(history)
                if (state == Failed) source.onGet = { _, _ -> CandleReply.Failed }
                lookAt(0)
                assertEquals(state, chart.older.value)

                chart.hide()
                runCurrent()

                assertEquals(state, chart.older.value)
            }
        }
    }

    @Test
    fun `L-21 a page that loses the network fails at once and does not count`() =
        chartTest {
            open(History(1_000))
            source.hold(2)
            source.onGet = { _, _ -> CandleReply.Failed }
            lookAt(0)

            network.online.value = false
            runCurrent()
            assertEquals(Failed, chart.older.value)
            network.online.value = true
            pass(10.seconds)
            assertEquals(1, pages.size)
            retryPages(4)

            assertEquals(listOf(false, false, false, false, true), hosts(pages))
        }

    @Test
    fun `L-21 a page that began without a network starts again when it returns`() =
        chartTest {
            val history = History(1_000)
            open(history)
            network.online.value = false
            runCurrent()
            source.hold(2)
            lookAt(0)
            assertEquals(Loading, chart.older.value)

            network.online.value = true
            runCurrent()

            assertEquals(2, pages.size)
            assertEquals(600, chart.candles.value.size)
        }

    @Test
    fun `L-21 rejected replies count and a 429 does not`() {
        val unreadable = CandleReply.Ok("[[")
        for ((reply, switches) in listOf(
            unreadable to true,
            CandleReply.Refused(429, 1.seconds) to false,
        )) {
            chartTest {
                open(History(1_000))
                source.onGet = { _, _ -> reply }
                lookAt(0)
                repeat(3) {
                    retryPages(1)
                    pass(1.seconds)
                }

                assertEquals(listOf(false, false, false, switches), hosts(pages), "$reply")
            }
        }
    }

    @Test
    fun `L-21 rejected normal replies count`() =
        chartTest {
            source.onGet = { _, _ -> CandleReply.Ok("[[") }
            chart.show()
            runCurrent()
            repeat(3) {
                chart.retry()
                runCurrent()
            }

            assertEquals(listOf(false, false, false, true), hosts(source.addresses))
        }

    @Test
    fun `L-21 a page counts when the price joins the host of the candles`() =
        chartTest {
            open(History(1_000))
            source.onGet = { _, _ -> CandleReply.Failed }
            lookAt(0)
            retryPages(2)
            val page = source.hold(5)
            retryPages(1)
            price.switchHost()
            page.complete(CandleReply.Failed)
            runCurrent()

            retryPages(3)

            assertEquals(listOf(false, false, false, true, true, true, false), hosts(pages))
        }

    @Test
    fun `L-20 L-21 a page that waited for a 429 counts for the host it then uses`() =
        chartTest {
            open(History(1_000))
            val page = source.hold(2)
            val fetch = source.hold(5)
            source.onGet = { address, number ->
                if ("endTime" !in address && number > 5) awaitCancellation()
                CandleReply.Failed
            }
            lookAt(0)
            price.sendReload()
            repeat(2) {
                chart.retry()
                runCurrent()
            }
            page.complete(CandleReply.Refused(429, 5.seconds))
            runCurrent()
            fetch.complete(CandleReply.Failed)
            runCurrent()

            pass(5.seconds)
            retryPages(3)

            assertEquals(listOf(false, true, true, true, false), hosts(pages))
        }
}
