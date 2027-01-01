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
    @Test
    fun `CT-3 no order of events mixes intervals or breaks the candles`() {
        repeat(400) { seed -> chartTest(Random(seed)) { fuzz("seed $seed", Random(seed)) } }
    }

    private suspend fun ChartSetup.fuzz(
        label: String,
        random: Random,
    ) {
        var isBroken = true
        source.onGet = { address, _ ->
            val interval = address.substringAfter("interval=").substringBefore("&")
            val good = klinesText(3, MINUTES.getValue(interval))
            val reply = if (isBroken) randomReply(random, good) else CandleReply.Ok(good)
            delay(random.nextLong(if (isBroken) 14_000 else 500).milliseconds)
            reply
        }
        var chosen = "15m"
        chart.show()
        price.connect()
        repeat(60) {
            when (random.nextInt(12)) {
                in 0..5 -> price.send(randomUpdate(random))
                6 -> price.sendReload()
                7, 8 -> chosen = MINUTES.keys.random(random).also { chart.changeInterval(it) }
                9 -> if (random.nextBoolean()) chart.hide() else chart.show()
                10 -> network.online.value = random.nextBoolean()
                else -> pass(random.nextLong(6_000).milliseconds)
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

    private fun ChartSetup.check(
        label: String,
        chosen: String,
    ) {
        val candles = chart.candles.value
        assertTrue(candles.all { it.interval == chosen }, "$label: not only $chosen")
        assertEquals(candles.map { it.start }.distinct().sorted(), candles.map { it.start }, label)
        val isShown = chart.state.value in listOf(ChartState.Ready, ChartState.Outdated)
        assertTrue(!isShown || candles.isNotEmpty(), "$label: no candles")
    }

    private fun randomReply(
        random: Random,
        good: String,
    ): CandleReply =
        when (random.nextInt(8)) {
            0 -> CandleReply.Failed
            1 -> CandleReply.Refused(429, random.nextLong(1_000, 20_000).milliseconds)
            2 -> CandleReply.Refused(503, null)
            3 -> CandleReply.Ok(good.take(random.nextInt(good.length)))
            4 -> CandleReply.Ok(good.replace(random.nextInt(10).digitToChar(), '-'))
            5 -> CandleReply.Ok("[]")
            else -> CandleReply.Ok(good)
        }

    private fun randomUpdate(random: Random): CandleUpdate {
        val (interval, minutes) = MINUTES.entries.random(random)
        val candle = parsedCandles(klinesText(1, minutes), interval).single()
        return candle.copy(
            start = candle.start + minutes.minutes * random.nextInt(-1, 7),
            trades = random.nextLong(200),
            finished = random.nextBoolean(),
        )
    }
}
