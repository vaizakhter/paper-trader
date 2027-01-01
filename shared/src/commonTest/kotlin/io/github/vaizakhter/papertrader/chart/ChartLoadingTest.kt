package io.github.vaizakhter.papertrader.chart

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class ChartLoadingTest {
    private val main15m =
        "https://data-api.binance.vision/api/v3/klines?symbol=BTCUSDT&interval=15m&limit=300"
    private val backup15m =
        "https://api.binance.com/api/v3/klines?symbol=BTCUSDT&interval=15m&limit=300"

    private fun ChartSetup.assertLiveCandlesOf(interval: String) {
        price.connect()
        assertTrue(price.addresses.last().endsWith("@kline_$interval"), "${price.addresses}")
    }

    @Test
    fun `B-1 C-1 C-3 C-4 a fresh load shows and saves 300 candles with their fetch time`() =
        chartTest {
            val text = klinesText(300)
            val parsed = parsedCandles(text, "15m")
            source.onGet = { _, _ -> CandleReply.Ok(text) }
            chart.show()
            runCurrent()

            assertEquals(ChartState.Ready, chart.state.value)
            assertEquals(parsed, chart.candles.value)
            assertEquals(clock.time, chart.updatedAt.value)
            assertEquals(listOf(main15m), source.addresses)
            assertEquals(SavedCandles(clock.time, parsed), store.saved["15m"])
            assertEquals(listOf("15m" to clock.time), store.savedTimes)
        }

    @Test
    fun `C-4 saved candles show first with their time then fresh candles replace them`() =
        chartTest {
            val oldTime = Instant.parse("2026-12-31T14:00:00Z")
            val old = parsedCandles(klinesText(2, firstPrice = 5_100_000L), "15m")
            val freshText = klinesText(3, firstPrice = 5_200_000L)
            val fresh = parsedCandles(freshText, "15m")
            store.saved["15m"] = SavedCandles(oldTime, old)
            val reply = source.hold(1)

            chart.show()
            runCurrent()
            assertEquals(ChartState.Refreshing, chart.state.value)
            assertEquals(old, chart.candles.value)
            assertEquals(oldTime, chart.updatedAt.value)
            assertEquals(listOf(main15m), source.addresses)

            clock.time = Instant.parse("2026-12-31T15:00:00Z")
            reply.complete(CandleReply.Ok(freshText))
            runCurrent()
            assertEquals(ChartState.Ready, chart.state.value)
            assertEquals(fresh, chart.candles.value)
            assertEquals(clock.time, chart.updatedAt.value)
            assertEquals(listOf("15m" to clock.time), store.savedTimes)
        }

    @Test
    fun `3-6 saved candles stay outdated when the fresh fetch fails`() =
        chartTest {
            val oldTime = Instant.parse("2026-12-31T14:00:00Z")
            val old = parsedCandles(klinesText(2), "15m")
            store.saved["15m"] = SavedCandles(oldTime, old)
            source.onGet = { _, _ -> CandleReply.Failed }

            chart.show()
            runCurrent()

            assertEquals(ChartState.Outdated, chart.state.value)
            assertEquals(old, chart.candles.value)
            assertEquals(oldTime, chart.updatedAt.value)
        }

    @Test
    fun `3-6 no network with saved candles is outdated and with nothing saved is failed`() =
        chartTest {
            val oldTime = Instant.parse("2026-12-31T14:00:00Z")
            val old = parsedCandles(klinesText(2), "15m")
            store.saved["15m"] = SavedCandles(oldTime, old)
            network.online.value = false

            chart.show()
            runCurrent()
            assertEquals(ChartState.Outdated, chart.state.value)
            assertEquals(old, chart.candles.value)
            assertEquals(oldTime, chart.updatedAt.value)
        }

    @Test
    fun `3-6 no network with nothing saved is failed`() =
        chartTest {
            network.online.value = false

            chart.show()
            runCurrent()

            assertEquals(ChartState.Failed, chart.state.value)
            assertTrue(chart.candles.value.isEmpty())
        }

    // The phone can report this wrongly, so the chart tries like the live price (L-17).
    @Test
    fun `C-15 a chart without a network loads when the phone reports it wrongly`() =
        chartTest(random = MaxRandom) {
            network.online.value = false
            source.onGet = { _, number ->
                if (number < 3) CandleReply.Failed else CandleReply.Ok(klinesText(2))
            }

            chart.show()
            runCurrent()
            assertEquals(1, source.addresses.size)
            pass(1.seconds)
            assertEquals(2, source.addresses.size)
            pass(2.seconds)

            assertEquals(ChartState.Ready, chart.state.value)
        }

    @Test
    fun `C-15 Retry tries without a network`() =
        chartTest(random = MaxRandom) {
            network.online.value = false
            chart.show()
            runCurrent()

            chart.retry()
            runCurrent()

            assertEquals(2, source.addresses.size)
        }

    @Test
    fun `C-15 a load that loses the network fails and is tried again`() =
        chartTest(random = MaxRandom) {
            source.hold(1)
            source.hold(2)
            chart.show()
            runCurrent()

            network.online.value = false
            runCurrent()

            assertEquals(ChartState.Failed, chart.state.value)
            assertEquals(listOf(1), source.cancelled)
            pass(1.seconds)
            assertEquals(2, source.addresses.size)
        }

    @Test
    fun `L-19 a returning network replaces the planned try`() =
        chartTest(random = MaxRandom) {
            source.onGet = { _, _ -> CandleReply.Failed }
            chart.show()
            runCurrent()
            pass(1.seconds)
            pass(2.seconds)
            pass(1.seconds)
            assertEquals(3, source.addresses.size)

            network.online.value = false
            runCurrent()
            network.online.value = true
            runCurrent()

            assertEquals(4, source.addresses.size)
            pass(7_999.milliseconds)
            assertEquals(4, source.addresses.size)
            pass(1.milliseconds)
            assertEquals(5, source.addresses.size)
        }

    @Test
    fun `L-19 a load that began without a network starts again when it returns`() =
        chartTest {
            network.online.value = false
            source.hold(1)
            source.hold(2)
            chart.show()
            runCurrent()

            network.online.value = true
            runCurrent()

            assertEquals(listOf(1), source.cancelled)
            assertEquals(2, source.addresses.size)
            assertEquals(ChartState.Loading, chart.state.value)
        }

    @Test
    fun `C-12 a late reply for an old interval is dropped`() =
        chartTest {
            val first = source.hold(1)
            val second = source.hold(2)

            chart.show()
            runCurrent()
            chart.changeInterval("1h")
            runCurrent()
            assertEquals(2, source.addresses.size)
            assertTrue(source.addresses[1].contains("interval=1h"), source.addresses[1])

            first.complete(CandleReply.Ok(klinesText(2, 15)))
            runCurrent()
            assertEquals(ChartState.Loading, chart.state.value)
            assertTrue(chart.candles.value.isEmpty())

            second.complete(CandleReply.Ok(klinesText(3, 60)))
            runCurrent()
            assertEquals(ChartState.Ready, chart.state.value)
            assertTrue(chart.candles.value.all { it.interval == "1h" })
            assertLiveCandlesOf("1h")
        }

    @Test
    fun `C-13 changing interval cancels the old fetch quietly and starts the new one`() =
        chartTest {
            source.hold(1)
            source.hold(2)

            chart.show()
            runCurrent()
            chart.changeInterval("1h")
            runCurrent()

            assertEquals(ChartState.Loading, chart.state.value)
            assertEquals(listOf(1), source.cancelled)
            assertEquals(2, source.addresses.size)
            assertTrue(source.addresses[1].contains("interval=1h"))
            assertTrue(chart.candles.value.isEmpty())
        }

    @Test
    fun `C-13 going to background cancels the fetch quietly`() =
        chartTest {
            source.hold(1)
            val second = source.hold(2)

            chart.show()
            runCurrent()
            chart.hide()
            runCurrent()

            assertEquals(ChartState.Hidden, chart.state.value)
            assertEquals(listOf(1), source.cancelled)
            assertNotEquals(ChartState.Failed, chart.state.value)

            chart.show()
            runCurrent()
            assertEquals(ChartState.Loading, chart.state.value)
            second.complete(CandleReply.Ok(klinesText(2)))
            runCurrent()
            assertEquals(ChartState.Ready, chart.state.value)
        }

    @Test
    fun `C-15 a failed fetch shows retry and auto retries with growing waits`() =
        chartTest(random = MaxRandom) {
            val text = klinesText(2)
            source.onGet = { _, number ->
                if (number <= 3) CandleReply.Failed else CandleReply.Ok(text)
            }
            chart.show()
            runCurrent()
            assertEquals(ChartState.Failed, chart.state.value)
            assertEquals(1, source.addresses.size)

            pass(999.milliseconds)
            assertEquals(1, source.addresses.size)
            pass(1.milliseconds)
            assertEquals(2, source.addresses.size)

            pass(1_999.milliseconds)
            assertEquals(2, source.addresses.size)
            pass(1.milliseconds)
            assertEquals(3, source.addresses.size)

            pass(3_999.milliseconds)
            assertEquals(3, source.addresses.size)
            pass(1.milliseconds)
            assertEquals(4, source.addresses.size)
            assertEquals(ChartState.Ready, chart.state.value)
        }

    @Test
    fun `C-15 Retry fetches at once after a failure`() =
        chartTest(random = MaxRandom) {
            val reply = source.hold(2)
            source.onGet = { _, number ->
                if (number == 1) CandleReply.Failed else reply.await()
            }
            chart.show()
            runCurrent()
            assertEquals(ChartState.Failed, chart.state.value)

            chart.retry()
            runCurrent()
            assertEquals(ChartState.Loading, chart.state.value)
            assertEquals(2, source.addresses.size)

            reply.complete(CandleReply.Ok(klinesText(2)))
            runCurrent()
            assertEquals(ChartState.Ready, chart.state.value)
        }

    @Test
    fun `3-6 a bad reply is rejected whole and old candles stay`() =
        chartTest {
            val oldTime = Instant.parse("2026-12-31T14:00:00Z")
            val old = parsedCandles(klinesText(2), "15m")
            store.saved["15m"] = SavedCandles(oldTime, old)
            source.onGet = { _, _ -> CandleReply.Ok(badKlinesText()) }

            chart.show()
            runCurrent()

            assertEquals(ChartState.Outdated, chart.state.value)
            assertEquals(old, chart.candles.value)
            assertEquals(oldTime, chart.updatedAt.value)
            assertEquals(emptyList(), store.saves)
        }

    @Test
    fun `N-4 3-6 a reply slower than 10 seconds times out as a failed fetch`() =
        chartTest(random = MaxRandom) {
            source.hold(1)

            chart.show()
            runCurrent()
            pass(9.seconds)
            assertEquals(ChartState.Loading, chart.state.value)
            assertEquals(1, source.addresses.size)

            pass(1.seconds)
            assertEquals(ChartState.Failed, chart.state.value)
            assertEquals(listOf(1), source.cancelled)
            pass(1.seconds)
            assertEquals(2, source.addresses.size)
        }

    @Test
    fun `N-4 a good network load finishes within 3 seconds`() =
        chartTest {
            source.onGet = { _, _ ->
                delay(3.seconds)
                CandleReply.Ok(klinesText(2))
            }

            chart.show()
            runCurrent()
            pass(3.seconds)

            assertEquals(ChartState.Ready, chart.state.value)
        }

    @Test
    fun `3-6 429 waits as Binance says then fetches`() =
        chartTest {
            val reply = source.hold(2)
            source.onGet = { _, number ->
                if (number == 1) CandleReply.Refused(429, 120.seconds) else reply.await()
            }

            chart.show()
            runCurrent()
            assertEquals(ChartState.Failed, chart.state.value)
            assertEquals(120.seconds, price.live.waitLeft())

            pass(119.seconds)
            assertEquals(1, source.addresses.size)
            pass(1.seconds)
            assertEquals(2, source.addresses.size)

            reply.complete(CandleReply.Ok(klinesText(2)))
            runCurrent()
            assertEquals(ChartState.Ready, chart.state.value)
        }

    @Test
    fun `3-6 418 with no Retry-After waits 60 seconds`() =
        chartTest {
            source.onGet = { _, number ->
                if (number == 1) CandleReply.Refused(418, null) else CandleReply.Failed
            }

            chart.show()
            runCurrent()
            assertEquals(60.seconds, price.live.waitLeft())
            pass(59.seconds)
            assertEquals(1, source.addresses.size)
            pass(1.seconds)
            assertEquals(2, source.addresses.size)
        }

    @Test
    fun `L-20 a network return does not shorten a wait`() =
        chartTest(random = MaxRandom) {
            price.live.restAskedToWait(120.seconds)

            chart.show()
            runCurrent()
            assertEquals(ChartState.Loading, chart.state.value)
            assertTrue(source.addresses.isEmpty())

            pass(10.seconds)
            network.online.value = false
            runCurrent()
            assertEquals(ChartState.Failed, chart.state.value)
            network.online.value = true
            runCurrent()
            assertTrue(source.addresses.isEmpty())

            pass(109.seconds)
            assertTrue(source.addresses.isEmpty())
            pass(1.seconds)
            assertEquals(1, source.addresses.size)
        }

    @Test
    fun `L-20 a REST 429 wait also applies while online`() =
        chartTest(random = MaxRandom) {
            val reply = source.hold(2)
            source.onGet = { _, number ->
                if (number == 1) CandleReply.Refused(429, 30.seconds) else reply.await()
            }

            chart.show()
            runCurrent()
            assertEquals(30.seconds, price.live.waitLeft())
            pass(29.seconds)
            assertEquals(1, source.addresses.size)
            pass(1.seconds)
            assertEquals(2, source.addresses.size)
        }

    @Test
    fun `3-6 saved candles that cannot be read are fetched as if nothing was saved`() =
        chartTest {
            val oldTime = Instant.parse("2026-12-31T14:00:00Z")
            store.saved["15m"] = SavedCandles(oldTime, parsedCandles(klinesText(2), "15m"))
            store.readThrows = true
            val text = klinesText(3)
            source.onGet = { _, _ -> CandleReply.Ok(text) }

            chart.show()
            runCurrent()

            assertEquals(ChartState.Ready, chart.state.value)
            assertEquals(parsedCandles(text, "15m"), chart.candles.value)
            assertEquals(listOf(main15m), source.addresses)
        }

    @Test
    fun `3-6 saving candles fails and the candles still show`() =
        chartTest {
            val text = klinesText(2)
            source.onGet = { _, _ -> CandleReply.Ok(text) }
            store.saveResult = false

            chart.show()
            runCurrent()

            assertEquals(ChartState.Ready, chart.state.value)
            assertEquals(parsedCandles(text, "15m"), chart.candles.value)
            assertEquals(1, store.saves.size)
            assertTrue(store.saved.isEmpty())
        }

    @Test
    fun `3-6 saving candles that throw still shows the candles`() =
        chartTest {
            val text = klinesText(2)
            source.onGet = { _, _ -> CandleReply.Ok(text) }
            store.saveThrows = true

            chart.show()
            runCurrent()

            assertEquals(ChartState.Ready, chart.state.value)
            assertEquals(parsedCandles(text, "15m"), chart.candles.value)
        }

    @Test
    fun `3-6 fast interval changes show only the last chosen interval`() =
        chartTest {
            val first = source.hold(1)
            val second = source.hold(2)
            val third = source.hold(3)

            chart.show()
            runCurrent()
            chart.changeInterval("1h")
            runCurrent()
            chart.changeInterval("4h")
            runCurrent()
            assertEquals(3, source.addresses.size)
            assertTrue(source.addresses[2].contains("interval=4h"))

            second.complete(CandleReply.Ok(klinesText(2, 60)))
            runCurrent()
            first.complete(CandleReply.Ok(klinesText(2, 15)))
            runCurrent()
            assertEquals(ChartState.Loading, chart.state.value)
            assertTrue(chart.candles.value.isEmpty())

            clock.time = Instant.parse("2026-12-31T14:40:00Z")
            third.complete(CandleReply.Ok(klinesText(4, 240)))
            runCurrent()
            assertEquals(ChartState.Ready, chart.state.value)
            assertTrue(chart.candles.value.all { it.interval == "4h" })
            assertLiveCandlesOf("4h")
            assertEquals(listOf("4h"), store.saved.keys.toList())
        }

    @Test
    fun `2-8 a live candle reload fetches the ready chart again`() =
        chartTest {
            val first = klinesText(2, firstPrice = 5_000_000L)
            val second = source.hold(2)
            source.onGet = { _, number ->
                if (number == 1) CandleReply.Ok(first) else second.await()
            }

            chart.show()
            runCurrent()
            assertEquals(ChartState.Ready, chart.state.value)

            price.connect()
            price.sendReload()
            assertEquals(ChartState.Refreshing, chart.state.value)
            assertEquals(2, source.addresses.size)

            val latest = klinesText(3, firstPrice = 5_100_000L)
            second.complete(CandleReply.Ok(latest))
            runCurrent()
            assertEquals(ChartState.Ready, chart.state.value)
            assertEquals(parsedCandles(latest, "15m"), chart.candles.value)
        }

    @Test
    fun `C-3 L-21 three candle failures switch only candles to the backup host`() =
        chartTest(random = MaxRandom) {
            source.onGet = { _, _ -> CandleReply.Failed }
            val priceHostBefore = price.live.host.value

            chart.show()
            runCurrent()
            pass(1.seconds)
            pass(2.seconds)
            assertEquals(3, source.addresses.size)
            assertEquals(listOf(main15m, main15m, main15m), source.addresses)

            pass(3_999.milliseconds)
            assertEquals(3, source.addresses.size)
            pass(1.milliseconds)
            assertEquals(4, source.addresses.size)
            assertEquals(backup15m, source.addresses[3])
            assertEquals(priceHostBefore, price.live.host.value)
        }

    @Test
    fun `L-21 backup failing three times switches back to main`() =
        chartTest(random = MaxRandom) {
            source.onGet = { _, _ -> CandleReply.Failed }

            chart.show()
            runCurrent()
            pass(1.seconds)
            pass(2.seconds)
            pass(4.seconds)
            pass(8.seconds)
            pass(16.seconds)
            pass(30.seconds)

            assertEquals(7, source.addresses.size)
            assertEquals(
                listOf(main15m, main15m, main15m, backup15m, backup15m, backup15m, main15m),
                source.addresses,
            )
        }

    @Test
    fun `L-21 when the live price switches host the next candle fetch joins it`() =
        chartTest {
            val reply = source.hold(2)
            source.onGet = { _, number ->
                if (number == 1) CandleReply.Ok(klinesText(2)) else reply.await()
            }

            chart.show()
            runCurrent()
            assertEquals(ChartState.Ready, chart.state.value)

            price.switchHost()
            assertTrue(price.live.host.value.onBackup)
            price.sendReload()
            assertEquals(2, source.addresses.size)
            assertEquals(backup15m, source.addresses[1])
        }

    @Test
    fun `L-20 418 is not counted toward switching host`() =
        chartTest(random = MaxRandom) {
            source.onGet = { _, number ->
                when (number) {
                    1, 2, 4, 5 -> CandleReply.Failed
                    3 -> CandleReply.Refused(418, 10.seconds)
                    else -> CandleReply.Failed
                }
            }

            chart.show()
            runCurrent()
            pass(1.seconds)
            pass(2.seconds)
            pass(9.seconds)
            assertEquals(3, source.addresses.size)
            pass(1.seconds)
            assertEquals(4, source.addresses.size)
            assertEquals(main15m, source.addresses[3])
            pass(4.seconds)
            assertEquals(5, source.addresses.size)
            assertEquals(backup15m, source.addresses[4])
        }

    @Test
    fun `2-5 no network for 5 minutes does not count toward switching host`() =
        chartTest(random = MaxRandom) {
            source.onGet = { _, _ -> CandleReply.Failed }

            chart.show()
            runCurrent()
            pass(1.seconds)
            assertEquals(2, source.addresses.size)

            network.online.value = false
            runCurrent()
            pass(5.minutes)
            val sent = source.addresses.size
            assertTrue(sent > 10, "only $sent tries without a network")
            assertTrue(source.addresses.all { it == main15m }, "${source.addresses}")

            network.online.value = true
            runCurrent()
            assertEquals(sent + 1, source.addresses.size)
            assertEquals(main15m, source.addresses.last())
            pass(30.seconds)
            assertEquals(backup15m, source.addresses.last())
        }
}
