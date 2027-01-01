package io.github.vaizakhter.papertrader.chart

import io.github.vaizakhter.papertrader.price.CandleUpdate
import kotlinx.coroutines.delay
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

private val MINUTES = mapOf("1m" to 1, "15m" to 15, "1h" to 60, "4h" to 240, "1d" to 1_440)

/** CT-3: random replies, live messages, interval changes, network changes and leaving. */
class ChartFuzzTest {
    private var replaced = 0
    private var added = 0
    private var withPages = 0

    @Test
    fun `CT-3 no order of events mixes intervals or breaks the candles`() {
        repeat(400) { seed -> chartTest(Random(seed)) { fuzz("seed $seed", Random(seed)) } }
        assertTrue(replaced > 500 && added > 500, "only $replaced replaced and $added added")
        assertTrue(withPages > 500, "only $withPages updates with older pages")
    }

    private suspend fun ChartSetup.fuzz(
        label: String,
        random: Random,
    ) {
        var isBroken = true
        source.onGet = { address, _ ->
            val interval = address.substringAfter("interval=").substringBefore("&")
            val minutes = MINUTES.getValue(interval)
            val end = address.substringAfter("endTime=", "").toLongOrNull()
            val good =
                if (end == null) {
                    val moved = random.nextInt(-1, 3) * minutes * 60_000L
                    klinesText(3, minutes, start = CHART_START + moved)
                } else {
                    klinesText(300, minutes, start = end + 1 - 300 * minutes * 60_000L)
                }
            val reply = if (isBroken) randomReply(random, good) else CandleReply.Ok(good)
            val isSlow = isBroken && random.nextInt(8) == 0
            delay(random.nextLong(if (isSlow) 14_000 else 500).milliseconds)
            reply
        }
        var chosen = "15m"
        chart.show()
        price.connect()
        repeat(120) {
            when (random.nextInt(24)) {
                in 0..14 -> {
                    sendUpdate(random)
                }

                15 -> {
                    price.sendReload()
                }

                16 -> {
                    chosen = MINUTES.keys.random(random).also { chart.changeInterval(it) }
                }

                17 -> {
                    chart.hide()
                }

                18, 19 -> {
                    chart.show()
                }

                21 -> {
                    chart.candles.value
                        .firstOrNull()
                        ?.let { chart.showsFrom(it.start) }
                }

                22 -> {
                    chart.retryOlder()
                }

                20 -> {
                    network.online.value = random.nextBoolean()
                }

                else -> {
                    pass(random.nextLong(6_000).milliseconds)
                }
            }
            if (random.nextInt(3) > 0) {
                runCurrent()
                check(label, chosen)
            }
        }
        isBroken = false
        network.online.value = true
        chart.show()
        pass(2.minutes)
        check(label, chosen)
        assertEquals(ChartState.Ready, chart.state.value, label)
    }

    private fun ChartSetup.sendUpdate(random: Random) {
        val before = chart.candles.value
        price.send(randomUpdate(random))
        val after = chart.candles.value
        if (after.size == before.size && after != before) replaced++
        if (after.size == before.size + 1) added++
        withPages += if (after.size > 300) 1 else 0
    }

    private fun ChartSetup.check(
        label: String,
        chosen: String,
    ) {
        val candles = chart.candles.value
        assertTrue(candles.all { it.interval == chosen }, "$label: not only $chosen")
        assertEquals(candles.map { it.start }.distinct().sorted(), candles.map { it.start }, label)
        val steps = candles.zipWithNext { a, b -> b.start - a.start }
        assertTrue(steps.all { it == MINUTES.getValue(chosen).minutes }, "$label: a hole")
        val isShown = chart.state.value in listOf(ChartState.Ready, ChartState.Outdated)
        assertTrue(!isShown || candles.isNotEmpty(), "$label: no candles")
    }

    private fun randomReply(
        random: Random,
        good: String,
    ): CandleReply =
        when (random.nextInt(16)) {
            0 -> CandleReply.Failed
            1 -> CandleReply.Refused(429, random.nextLong(1_000, 20_000).milliseconds)
            2 -> CandleReply.Refused(503, null)
            3 -> CandleReply.Ok(good.take(random.nextInt(good.length)))
            4 -> CandleReply.Ok(good.replace(random.nextInt(10).digitToChar(), '-'))
            5 -> CandleReply.Ok("[]")
            else -> CandleReply.Ok(good)
        }

    // Mostly around the newest candle of the chart, so that many updates can join it.
    private fun ChartSetup.randomUpdate(random: Random): CandleUpdate {
        val (interval, minutes) = MINUTES.entries.random(random)
        val other = parsedCandles(klinesText(1, minutes), interval).single()
        val newest =
            chart.candles.value
                .lastOrNull()
                ?.takeIf { random.nextInt(5) > 0 } ?: other
        // A missing candle stops all joining for 5 seconds, so most updates fit.
        val fits = if (newest.finished) 1 else 0
        val steps = if (random.nextInt(20) == 0) random.nextInt(-1, 3) else fits
        return newest.copy(
            interval = if (random.nextInt(8) == 0) interval else newest.interval,
            start = newest.start + MINUTES.getValue(newest.interval).minutes * steps,
            trades = newest.trades + random.nextLong(-2, 6).coerceAtLeast(-newest.trades),
            finished = random.nextBoolean(),
        )
    }
}
