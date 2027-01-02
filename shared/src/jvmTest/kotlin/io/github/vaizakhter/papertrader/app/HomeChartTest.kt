package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.chart.CandleReply
import io.github.vaizakhter.papertrader.chart.ChartState
import io.github.vaizakhter.papertrader.chart.SavedCandles
import io.github.vaizakhter.papertrader.chart.TestNetwork
import io.github.vaizakhter.papertrader.chart.TestPrice
import io.github.vaizakhter.papertrader.chart.TestSource
import io.github.vaizakhter.papertrader.chart.TestStore
import io.github.vaizakhter.papertrader.chart.klinesText
import io.github.vaizakhter.papertrader.chart.parsedCandles
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Region
import io.github.vaizakhter.papertrader.storage.Ledger
import io.github.vaizakhter.papertrader.storage.OpenResult
import io.github.vaizakhter.papertrader.storage.TestPhone
import io.github.vaizakhter.papertrader.storage.testLedger
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class HomeChartTest {
    private val folder = Files.createTempDirectory("chart").toFile()
    private val phone = TestPhone(folder)
    private val candles = parsedCandles(klinesText(300), "15m")
    private val source = TestSource().apply { onGet = { _, _ -> CandleReply.Ok(klinesText(300)) } }
    private val store = TestStore()

    @AfterTest
    fun deleteFolder() {
        folder.deleteRecursively()
    }

    @Test
    fun `C-1 F-84 opening the app on Home fetches once and shows the newest 20 candles`() =
        chartTest { app, _ ->
            assertEquals(HomeCandles.Loading, app.homeCandles.value)

            app.enterForeground()
            pass()

            assertEquals(HomeCandles.Shown(candles.takeLast(20)), app.homeCandles.value)
            assertEquals(1, source.addresses.size)
        }

    @Test
    fun `C-4 the saved candles show while the fetch is still running`() =
        chartTest { app, _ ->
            store.saved["15m"] = SavedCandles(phone.time, candles.take(100))
            source.hold(1)

            app.enterForeground()
            pass()

            assertEquals(HomeCandles.Shown(candles.subList(80, 100)), app.homeCandles.value)
        }

    @Test
    fun `C-4 the saved candles are there after the app was closed`() {
        chartTest(savesInLedger = true) { app, _ ->
            app.enterForeground()
            pass()
        }
        chartTest(savesInLedger = true) { app, _ ->
            source.hold(2)

            app.enterForeground()
            pass()

            assertEquals(HomeCandles.Shown(candles.takeLast(20)), app.homeCandles.value)
        }
    }

    @Test
    fun `C-1 the candles still load when the saved data cannot be opened`() =
        chartTest { app, _ ->
            phone.opensDatabase = false

            app.enterForeground()
            pass()

            assertEquals(HomeCandles.Shown(candles.takeLast(20)), app.homeCandles.value)
        }

    @Test
    fun `C-4 the saved candles show after the data opens on a second try without network`() {
        chartTest(savesInLedger = true) { app, _ ->
            app.enterForeground()
            pass()
        }
        source.onGet = { _, _ -> CandleReply.Failed }
        chartTest(savesInLedger = true) { app, _ ->
            phone.opensDatabase = false
            app.enterForeground()
            pass()
            assertEquals(HomeCandles.Nothing, app.homeCandles.value)

            phone.opensDatabase = true
            app.tryAgain()
            pass()

            assertEquals(HomeCandles.Shown(candles.takeLast(20)), app.homeCandles.value)
        }
    }

    @Test
    fun `C-3 candles are saved after the data opens on a second try`() {
        chartTest(savesInLedger = true) { app, _ ->
            phone.opensDatabase = false
            app.enterForeground()
            pass()

            phone.opensDatabase = true
            app.tryAgain()
            pass()
        }
        source.onGet = { _, _ -> CandleReply.Failed }
        chartTest(savesInLedger = true) { app, _ ->
            app.enterForeground()
            pass()

            assertEquals(HomeCandles.Shown(candles.takeLast(20)), app.homeCandles.value)
        }
    }

    @Test
    fun `C-1 a closed app fetches nothing more`() =
        chartTest { app, _ ->
            source.onGet = { _, _ -> CandleReply.Failed }
            app.enterForeground()
            pass()
            app.close()
            runCurrent()
            val fetches = source.addresses.size

            advanceTimeBy(1.hours)
            runCurrent()

            assertEquals(fetches, source.addresses.size)
        }

    @Test
    fun `C-1 leaving while the data opens fetches nothing and coming back does`() =
        chartTest { app, _ ->
            app.enterForeground()
            app.enterBackground()
            pass()
            assertEquals(0, source.addresses.size)

            app.enterForeground()
            pass()
            assertEquals(1, source.addresses.size)
        }

    @Test
    fun `C-1 the chart is fetched again after the background`() =
        chartTest { app, _ ->
            app.enterForeground()
            pass()
            app.enterBackground()
            pass()

            app.enterForeground()
            pass()

            assertEquals(2, source.addresses.size)
        }

    @Test
    fun `C-32 twenty updates in a second redraw at most 4 times and the last one shows`() =
        chartTest { app, price ->
            app.enterForeground()
            price.connect()
            pass()
            val start = testScheduler.currentTime
            val redraws = mutableListOf<Long>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                app.homeCandles.collect { redraws += testScheduler.currentTime - start }
            }

            repeat(20) { number ->
                price.send(
                    candles.last().copy(close = Price(candles.last().close.cents + number + 1)),
                )
                advanceTimeBy(50.milliseconds)
                runCurrent()
            }
            pass()

            // The first entry is what already showed.
            assertEquals(listOf(0L, 250L, 500L, 750L), redraws.drop(1).filter { it < 1_000 })
            val newest = (app.homeCandles.value as HomeCandles.Shown).newest.last()
            assertEquals(candles.last().close.cents + 20, newest.close.cents)
        }

    // Source: the intervals of Binance, in the order of the tabs of C-2.
    @Test
    fun `C-2 C-30 each time tab loads its own interval`() =
        chartTest { app, _ ->
            app.enterForeground()
            pass()

            for (tab in TimeTab.entries) {
                app.chooseTab(tab)
                pass()
            }

            val intervals =
                source.addresses.map {
                    it
                        .substringAfter(
                            "interval=",
                        ).substringBefore('&')
                }
            assertEquals(listOf("15m", "1m", "15m", "1h", "4h", "1d"), intervals)
        }

    @Test
    fun `3_2 the big chart has the placeholder until the candles of the new tab are there`() =
        chartTest { app, _ ->
            assertEquals(BigChart.Loading, app.bigChart.value)
            app.enterForeground()
            pass()
            assertEquals(candles, (app.bigChart.value as BigChart.Shown).candles)
            val reply = source.hold(2)

            app.chooseTab(TimeTab.OneHour)
            pass()
            assertEquals(BigChart.Loading, app.bigChart.value)

            reply.complete(CandleReply.Ok(klinesText(300, intervalMinutes = 60)))
            pass()
            val shown = app.bigChart.value as BigChart.Shown
            assertEquals(ChartState.Ready, shown.state)
            assertEquals("1h", shown.candles.first().interval)
        }

    @Test
    fun `C-15 Retry after a failed load fetches at once`() =
        chartTest { app, _ ->
            source.onGet = { _, _ -> CandleReply.Failed }
            app.enterForeground()
            advanceTimeBy(300.milliseconds)
            runCurrent()
            assertEquals(BigChart.Failed, app.bigChart.value)
            source.onGet = { _, _ -> CandleReply.Ok(klinesText(300)) }
            val fetches = source.addresses.size

            app.retryChart()
            runCurrent()

            assertEquals(fetches + 1, source.addresses.size)
            pass()
            assertEquals(candles, (app.bigChart.value as BigChart.Shown).candles)
        }

    @Test
    fun `C-32 prices and candles together redraw the big chart at most 4 times a second`() =
        chartTest { app, price ->
            app.enterForeground()
            price.connect()
            pass()
            val start = testScheduler.currentTime
            val redraws = mutableListOf<Long>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                app.bigChart.collect { redraws += testScheduler.currentTime - start }
            }

            repeat(20) { number ->
                price.send(
                    candles.last().copy(close = Price(candles.last().close.cents + number + 1)),
                )
                price.trade(number + 1, 5_100_000L + number)
                advanceTimeBy(50.milliseconds)
                runCurrent()
            }
            pass()

            // The first entry is what already showed.
            assertEquals(listOf(0L, 250L, 500L, 750L), redraws.drop(1).filter { it < 1_000 })
            val shown = app.bigChart.value as BigChart.Shown
            assertEquals(
                candles.last().close.cents + 20,
                shown.candles
                    .last()
                    .close.cents,
            )
            assertEquals(Price(5_100_019), shown.live)
        }

    // F-85: the card keeps the last known price, so the line has to stay at it too.
    @Test
    fun `C-20 C-39 the line stays at the last price while the price is not live`() =
        chartTest { app, price ->
            app.enterForeground()
            price.connect()
            price.trade(1, 5_107_505)
            pass()

            price.disconnect()
            pass()

            assertEquals(Price(5_107_505), (app.bigChart.value as BigChart.Shown).live)
            assertEquals("$51,075.05", app.home.value.card.price)
        }

    private fun TestScope.pass() {
        advanceTimeBy(1.seconds)
        runCurrent()
    }

    // `runTest` never ends while an app keeps retrying, so a failed test must close its app too.
    private fun chartTest(
        savesInLedger: Boolean = false,
        body: TestScope.(PaperTrader, TestPrice) -> Unit,
    ) = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        phone.dispatcher = dispatcher
        val network = TestNetwork()
        val price = TestPrice(this, network)
        val ledger = SlowToOpen(testLedger(phone))
        val saved = if (savesInLedger) LedgerCandles(ledger) else store
        val chart = testChart(price.live, network, dispatcher, phone.clock, source, saved)
        val region = Region('.', ',', 3, 3, clock24 = true, offsetAt = { 0.hours })
        val app =
            PaperTrader(
                ledger,
                price.live,
                chart,
                phone.clock,
                region,
                dispatcher,
            ) {}
        try {
            body(app, price)
        } finally {
            app.close()
            runCurrent()
        }
    }
}

private class SlowToOpen(
    private val ledger: Ledger,
) : Ledger by ledger {
    override suspend fun open(): OpenResult {
        delay(100.milliseconds)
        return ledger.open()
    }
}
