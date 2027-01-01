package io.github.vaizakhter.papertrader.chart

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class ChartRaceTest {
    @Test
    fun `C-1 an interval chosen while saved candles are read is loaded`() =
        chartTest {
            val read = CompletableDeferred<Unit>()
            store.heldRead = read
            store.saved["15m"] = SavedCandles(clock.time, parsedCandles(klinesText(2), "15m"))
            source.hold(1)
            chart.show()
            runCurrent()

            chart.changeInterval("1h")
            read.complete(Unit)
            runCurrent()

            assertEquals(ChartState.Loading, chart.state.value)
            assertTrue(chart.candles.value.isEmpty(), "15m candles on the 1h chart")
            assertEquals(1, source.addresses.size)
            assertTrue("interval=1h" in source.addresses.single(), "${source.addresses}")
        }

    @Test
    fun `3-6 the candles of the old interval go at once when another one is chosen`() =
        chartTest {
            source.onGet = { _, _ -> CandleReply.Ok(klinesText(2)) }
            chart.show()
            runCurrent()
            assertEquals(ChartState.Ready, chart.state.value)
            store.heldRead = CompletableDeferred()

            chart.changeInterval("1h")
            runCurrent()

            assertEquals(ChartState.Loading, chart.state.value)
            assertTrue(chart.candles.value.isEmpty(), "15m candles on the 1h chart")
            assertEquals(null, chart.updatedAt.value)
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `3-2 the candles are there before the chart is Ready`() =
        chartTest {
            source.onGet = { _, _ -> CandleReply.Ok(klinesText(2)) }
            val candlesWhenReady = mutableListOf<Int>()
            test.backgroundScope.launch(UnconfinedTestDispatcher(test.testScheduler)) {
                chart.state.collect { state ->
                    if (state == ChartState.Ready) candlesWhenReady += chart.candles.value.size
                }
            }

            chart.show()
            runCurrent()

            assertEquals(listOf(2), candlesWhenReady)
        }

    @Test
    fun `3-2 a change of interval while Hidden fetches nothing`() =
        chartTest {
            chart.changeInterval("1h")
            runCurrent()

            assertEquals(ChartState.Hidden, chart.state.value)
            assertTrue(source.addresses.isEmpty())
        }

    @Test
    fun `C-3 a save that is running ends when the app goes to background`() =
        chartTest {
            source.onGet = { _, _ -> CandleReply.Ok(klinesText(2)) }
            val save = CompletableDeferred<Unit>()
            store.heldSave = save
            chart.show()
            runCurrent()

            chart.hide()
            runCurrent()
            save.complete(Unit)
            runCurrent()

            assertEquals(parsedCandles(klinesText(2), "15m"), store.saved["15m"]?.candles)
        }

    // The flow of `online` skips a value that changes back before it is read.
    @Test
    fun `C-15 a network loss that is too short to be seen does not stop the tries`() =
        chartTest(random = MaxRandom) {
            source.onGet = { _, number ->
                if (number == 1) {
                    // In the chart's own queue, so that it comes before the chart reads the flow.
                    CoroutineScope(currentCoroutineContext() + Job()).launch {
                        network.online.value = true
                    }
                    network.online.value = false
                }
                CandleReply.Failed
            }
            chart.show()
            runCurrent()
            assertEquals(1, source.addresses.size)

            pass(1.minutes)

            assertTrue(source.addresses.size > 3, "${source.addresses.size} tries")
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `3-6 the chart is never Ready without candles when the interval changes`() =
        chartTest {
            source.onGet = { _, _ -> CandleReply.Ok(klinesText(2)) }
            chart.show()
            runCurrent()
            val statesWithoutCandles = mutableListOf<ChartState>()
            test.backgroundScope.launch(UnconfinedTestDispatcher(test.testScheduler)) {
                chart.candles.collect { candles ->
                    if (candles.isEmpty()) statesWithoutCandles += chart.state.value
                }
            }

            chart.changeInterval("1h")
            runCurrent()

            assertEquals(listOf<ChartState>(ChartState.Loading), statesWithoutCandles)
        }

    // The network goes and returns during the read, and its return fetches (L-19).
    private fun ChartSetup.loadDuringSlowRead(saved: SavedCandles?) {
        val fresh = klinesText(5, 60)
        source.onGet = { _, number ->
            if (number == 2) CandleReply.Ok(fresh) else CandleReply.Failed
        }
        chart.show()
        runCurrent()
        val read = CompletableDeferred<Unit>()
        store.heldRead = read
        saved?.let { store.saved["1h"] = it }
        chart.changeInterval("1h")
        runCurrent()
        network.online.value = false
        runCurrent()
        network.online.value = true
        runCurrent()
        assertEquals(parsedCandles(fresh, "1h"), chart.candles.value)

        saved?.let { store.saved["1h"] = it }
        read.complete(Unit)
        runCurrent()

        assertEquals(parsedCandles(fresh, "1h"), chart.candles.value)
        assertEquals(ChartState.Outdated, chart.state.value)
    }

    @Test
    fun `3-7 a slow read of an old set does not replace fresh candles`() =
        chartTest {
            loadDuringSlowRead(
                SavedCandles(clock.time, parsedCandles(klinesText(3, 60), "1h")),
            )
        }

    @Test
    fun `3-7 a slow read of nothing does not remove fresh candles`() =
        chartTest {
            store.saveThrows = true
            loadDuringSlowRead(saved = null)
        }

    @Test
    fun `L-21 a fetch that is running moves to the new host of the price`() =
        chartTest {
            source.hold(1)
            source.hold(2)
            chart.show()
            runCurrent()

            price.switchHost()

            assertEquals(listOf(1), source.cancelled)
            val hosts = source.addresses.map { it.substringBefore("/api/v3") }
            assertEquals(
                listOf("https://data-api.binance.vision", "https://api.binance.com"),
                hosts,
            )
        }

    @Test
    fun `C-13 going to background while saved candles are read sends nothing`() =
        chartTest {
            val read = CompletableDeferred<Unit>()
            store.heldRead = read
            chart.show()
            runCurrent()

            chart.hide()
            read.complete(Unit)
            runCurrent()

            assertEquals(ChartState.Hidden, chart.state.value)
            assertTrue(source.addresses.isEmpty())
        }

    @Test
    fun `C-12 a cancelled fetch that ends with an error does not fail the new one`() =
        chartTest {
            val second = source.hold(2)
            source.onGet = { _, number ->
                if (number == 1) {
                    try {
                        awaitCancellation()
                    } catch (_: CancellationException) {
                        error("The connection broke")
                    }
                } else {
                    second.await()
                }
            }
            chart.show()
            runCurrent()

            chart.changeInterval("1h")
            runCurrent()

            assertEquals(ChartState.Loading, chart.state.value)
            second.complete(CandleReply.Ok(klinesText(2, 60)))
            runCurrent()
            assertEquals(ChartState.Ready, chart.state.value)
        }

    @Test
    fun `L-20 a wait that grows while a fetch waits is waited out`() =
        chartTest {
            price.live.restAskedToWait(30.seconds)
            chart.show()
            runCurrent()
            pass(5.seconds)
            price.live.restAskedToWait(2.minutes)

            pass(2.minutes - 1.milliseconds)
            assertTrue(source.addresses.isEmpty(), "${source.addresses}")
            pass(1.milliseconds)
            assertEquals(1, source.addresses.size)
        }

    // L-21: two failures on the main host and one on the backup are not three in a row on one host.
    @Test
    fun `L-21 failures of the old host do not count after candles join the new one`() =
        chartTest(random = MaxRandom) {
            source.onGet = { _, _ -> CandleReply.Failed }
            chart.show()
            runCurrent()
            pass(1.seconds)
            assertEquals(2, source.addresses.size)

            price.switchHost()
            price.disconnect()
            pass(2.seconds)
            pass(4.seconds)

            assertEquals(4, source.addresses.size)
            val hosts = source.addresses.drop(2).map { it.substringBefore("/api/v3") }
            assertEquals(List(2) { "https://api.binance.com" }, hosts)
        }
}
