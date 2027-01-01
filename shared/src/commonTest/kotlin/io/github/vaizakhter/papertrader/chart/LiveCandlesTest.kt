package io.github.vaizakhter.papertrader.chart

import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.price.CandleUpdate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class LiveCandlesTest {
    private val loaded = parsedCandles(klinesText(3), "15m")
    private val last = loaded.last()

    private fun CandleUpdate.later(
        by: Duration = 15.minutes,
        finished: Boolean = false,
    ) = copy(start = start + by, trades = 1, finished = finished)

    private fun ChartSetup.openLive(text: String = klinesText(3)) {
        source.onGet = { _, _ -> CandleReply.Ok(text) }
        chart.show()
        runCurrent()
        price.connect()
        assertEquals(ChartState.Ready, chart.state.value)
    }

    @Test
    fun `C-7 C-36 an update for the last candle replaces it exactly`() =
        chartTest {
            openLive()
            val update = last.copy(close = Price(5_107_505), trades = last.trades + 1)
            val wide = update.copy(high = Price(5_200_000), low = Price(4_900_001))

            price.send(wide)

            assertEquals(loaded.dropLast(1) + wide, chart.candles.value)
            assertEquals(1, source.addresses.size)
        }

    @Test
    fun `C-11 3-9 an update with fewer trades or an earlier candle is ignored`() =
        chartTest {
            openLive()
            val newest = last.copy(trades = last.trades + 10)
            price.send(newest)

            price.send(newest.copy(trades = newest.trades - 1, close = newest.low))
            price.send(loaded[1].copy(trades = newest.trades + 99))

            assertEquals(loaded.dropLast(1) + newest, chart.candles.value)
            assertEquals(1, source.addresses.size)
        }

    @Test
    fun `C-8 the next candle is added after a finished one in every interval`() {
        val lengths =
            mapOf("1m" to 1.minutes, "15m" to 15.minutes, "1h" to 1.hours) +
                mapOf("4h" to 4.hours, "1d" to 1.days)
        for ((interval, length) in lengths) {
            chartTest {
                chart.changeInterval(interval)
                openLive(klinesText(3, length.inWholeMinutes.toInt()))
                val final =
                    chart.candles.value
                        .last()
                        .copy(finished = true)
                val next = final.later(by = length)

                price.send(final)
                price.send(next)

                assertEquals(listOf(final, next), chart.candles.value.takeLast(2), interval)
                assertEquals(4, chart.candles.value.size, interval)
                assertEquals(1, source.addresses.size, interval)
            }
        }
    }

    @Test
    fun `C-8 C-9 the next candle after an unfinished one loads again`() =
        chartTest {
            openLive()
            source.onGet = { _, _ -> source.hold(9).await() }

            price.send(last.later())

            assertEquals(ChartState.Refreshing, chart.state.value)
            assertEquals(loaded, chart.candles.value)
            assertEquals(2, source.addresses.size)
        }

    @Test
    fun `C-9 a candle that is too far ahead loads again`() {
        for (by in listOf(30.minutes, 15.minutes + 1.milliseconds, 1.milliseconds)) {
            chartTest {
                openLive()
                price.send(last.copy(finished = true))

                price.send(last.later(by))

                assertEquals(2, source.addresses.size, "$by ahead")
            }
        }
    }

    @Test
    fun `C-9 missing candles are fetched at most once in 5 seconds`() =
        chartTest {
            openLive()
            price.send(last.later(30.minutes))
            assertEquals(2, source.addresses.size)
            assertEquals(ChartState.Ready, chart.state.value)
            pass(1.seconds)

            price.send(last.later(30.minutes))
            price.send(last.copy(trades = last.trades + 1))
            price.sendReload()

            assertEquals(ChartState.Ready, chart.state.value)
            assertEquals(loaded, chart.candles.value)
            pass(3_999.milliseconds)
            assertEquals(2, source.addresses.size)
            pass(1.milliseconds)
            assertEquals(3, source.addresses.size)
            pass(20.seconds)
            assertEquals(3, source.addresses.size)
        }

    @Test
    fun `C-9 a broken candle also loads at most once in 5 seconds`() =
        chartTest {
            openLive()
            repeat(5) { price.sendReload() }

            assertEquals(2, source.addresses.size)
            pass(5.seconds)
            assertEquals(3, source.addresses.size)
        }

    @Test
    fun `C-9 a change of interval or leaving ends the wait for missing candles`() {
        for (leave in listOf(true, false)) {
            chartTest {
                openLive()
                repeat(3) { price.send(last.later(30.minutes)) }
                if (leave) chart.hide() else chart.changeInterval("1h")
                runCurrent()
                val sent = source.addresses.size

                pass(9.seconds)

                assertEquals(sent, source.addresses.size, "leave $leave")
            }
        }
    }

    @Test
    fun `C-9 missing candles found before the network goes are fetched when it is back`() =
        chartTest(random = MaxRandom) {
            openLive()
            repeat(2) { price.sendReload() }
            network.online.value = false
            source.onGet = { _, _ -> CandleReply.Failed }
            runCurrent()
            pass(5.seconds)
            assertEquals(ChartState.Outdated, chart.state.value)

            source.onGet = { _, _ -> CandleReply.Ok(klinesText(4)) }
            network.online.value = true
            runCurrent()

            assertEquals(ChartState.Ready, chart.state.value)
            assertEquals(4, chart.candles.value.size)
        }

    @Test
    fun `C-10 a hole inside a good reply is accepted`() =
        chartTest {
            val before = klinesText(2).dropLast(1)
            val after = klinesText(2, start = CHART_START + 80 * 60_000L + 2 * 900_000L)
            openLive("$before,${after.drop(1)}")
            assertEquals(4, chart.candles.value.size)

            price.send(
                chart.candles.value
                    .last()
                    .copy(finished = true),
            )
            pass(6.seconds)

            assertEquals(1, source.addresses.size)
        }

    @Test
    fun `C-6 updates during a load are applied in order when it ends`() =
        chartTest {
            val reply = source.hold(1)
            chart.show()
            runCurrent()
            price.connect()
            val final = last.copy(trades = last.trades + 2, finished = true)

            price.send(last.copy(trades = last.trades + 1))
            price.send(final)
            price.send(final.later())
            price.send(final.later().copy(trades = 7, finished = true))
            price.send(final.later(30.minutes))
            assertTrue(chart.candles.value.isEmpty())
            reply.complete(CandleReply.Ok(klinesText(3)))
            runCurrent()

            val next = final.later().copy(trades = 7, finished = true)
            val joined = loaded.dropLast(1) + final + next + final.later(30.minutes)
            assertEquals(joined, chart.candles.value)
            assertEquals(1, source.addresses.size)
        }

    @Test
    fun `L-14 more updates than the buffer holds during a load load again`() =
        chartTest {
            val reply = source.hold(1)
            val second = source.hold(2)
            chart.show()
            runCurrent()
            price.connect()
            repeat(70) { price.send(last.copy(trades = last.trades + it)) }

            reply.complete(CandleReply.Ok(klinesText(3)))
            runCurrent()

            assertEquals(2, source.addresses.size)
            second.complete(CandleReply.Ok(klinesText(3)))
            runCurrent()
            assertEquals(
                last.trades + 69,
                chart.candles.value
                    .last()
                    .trades,
            )
        }

    @Test
    fun `3-2 updates are ignored while the chart is Outdated or Failed`() {
        for (saved in listOf(loaded, null)) {
            chartTest(random = MaxRandom) {
                saved?.let { store.saved["15m"] = SavedCandles(clock.time, it) }
                source.onGet = { _, _ -> CandleReply.Failed }
                chart.show()
                runCurrent()
                price.connect()

                price.send(last.copy(trades = last.trades + 5))
                price.send(last.later(30.minutes))

                assertEquals(saved.orEmpty(), chart.candles.value)
                assertEquals(1, source.addresses.size)
            }
        }
    }

    @Test
    fun `C-5 updates of another interval are ignored`() =
        chartTest {
            openLive()

            price.send(last.copy(interval = "1h", trades = last.trades + 5))
            price.send(last.later(30.minutes).copy(interval = "1h"))

            assertEquals(loaded, chart.candles.value)
            assertEquals(1, source.addresses.size)
        }

    @Test
    fun `C-11 a reply that is older than the chart does not take it back`() =
        chartTest {
            openLive()
            val final = last.copy(trades = last.trades + 9, finished = true)
            price.send(final)
            price.send(final.later())
            val shown = chart.candles.value

            price.sendReload()

            assertEquals(2, source.addresses.size)
            assertEquals(ChartState.Ready, chart.state.value)
            pass(5.seconds)
            assertEquals(shown.last(), chart.candles.value.last())
        }

    @Test
    fun `C-9 a fetched candle replaces the shown one with as many trades`() =
        chartTest {
            openLive()
            val fresh = klinesText(3, firstPrice = 5_100_000L)
            source.onGet = { _, _ -> CandleReply.Ok(fresh) }

            price.sendReload()

            assertEquals(parsedCandles(fresh, "15m"), chart.candles.value)
        }

    @Test
    fun `C-8 a reply does not make a finished candle unfinished`() =
        chartTest {
            openLive()
            val final = last.copy(finished = true)
            price.send(final)
            price.sendReload()

            price.send(final.later())

            assertEquals(listOf(final, final.later()), chart.candles.value.takeLast(2))
            assertEquals(2, source.addresses.size)
        }

    @Test
    fun `C-11 a reply that ends before a hole does not take the chart back`() =
        chartTest {
            val before = klinesText(2).dropLast(1)
            val after = klinesText(2, start = CHART_START + 10 * 900_000L)
            openLive("$before,${after.drop(1)}")
            val shown = chart.candles.value
            source.onGet = { _, _ -> CandleReply.Ok(klinesText(2)) }

            price.sendReload()

            assertEquals(2, source.addresses.size)
            assertEquals(ChartState.Ready, chart.state.value)
            assertEquals(shown, chart.candles.value)
        }

    @Test
    fun `C-9 a fetch that waited 5 seconds starts the next 5 seconds`() =
        chartTest {
            openLive()
            repeat(2) { price.sendReload() }
            pass(5.seconds)
            assertEquals(3, source.addresses.size)

            price.sendReload()

            pass(4_999.milliseconds)
            assertEquals(3, source.addresses.size)
            pass(1.milliseconds)
            assertEquals(4, source.addresses.size)
        }

    @Test
    fun `C-3 the saved set is the reply without live candles`() =
        chartTest {
            openLive()
            price.send(last.copy(trades = last.trades + 9, finished = true))
            price.send(last.later())

            price.sendReload()

            assertEquals(2, store.saves.size)
            assertEquals(loaded, store.saved["15m"]?.candles)
            assertEquals(4, chart.candles.value.size)
        }

    @Test
    fun `C-11 an older reply with fewer trades keeps the shown candle`() =
        chartTest {
            openLive()
            val shown = last.copy(trades = last.trades + 9)
            price.send(shown)

            price.sendReload()

            assertEquals(2, source.addresses.size)
            assertEquals(shown, chart.candles.value.last())
        }

    // The planned fetch is counted after coming back, because Hidden ignores it.
    @Test
    fun `C-9 C-13 broken candles before leaving plan nothing for the return`() =
        chartTest {
            openLive()
            repeat(3) { price.sendReload() }
            chart.hide()
            runCurrent()
            chart.show()
            runCurrent()
            val sent = source.addresses.size

            pass(9.seconds)

            assertEquals(sent, source.addresses.size)
        }
}
