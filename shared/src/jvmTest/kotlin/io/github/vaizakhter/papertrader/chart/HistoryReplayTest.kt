package io.github.vaizakhter.papertrader.chart

import io.github.vaizakhter.papertrader.price.CandleUpdate
import io.github.vaizakhter.papertrader.price.LivePrice
import io.github.vaizakhter.papertrader.price.SYMBOL
import io.github.vaizakhter.papertrader.price.Socket
import io.github.vaizakhter.papertrader.price.SocketEvent
import io.github.vaizakhter.papertrader.price.trade
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private const val REPLAYS_PER_PERIOD = 300
private val FAULTY_TIME = 8.minutes
private val QUIET_TIME = 3.minutes

/**
 * CT-2: real history as live updates, with drops, delays, late messages and failed fetches.
 * The official candle is the last update of each minute (design.md).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HistoryReplayTest {
    @Test
    fun `CT-2 3_7 the crash of 2020 ends as Binance's official candles`() =
        replayAll("crash-2020-03-12")

    @Test
    fun `CT-2 3_7 C-10 the stopped market of 2023 ends as Binance's official candles`() =
        replayAll("stop-2023-03-24")

    @Test
    fun `CT-2 3_7 a normal day ends as Binance's official candles`() =
        replayAll("normal-2026-12-30")

    private fun replayAll(name: String) {
        val history = RecordedCandles(name)
        repeat(REPLAYS_PER_PERIOD) { Replay(history, seed = it).run() }
    }

    private class Replay(
        private val history: RecordedCandles,
        seed: Int,
    ) : Clock {
        private val label = "${history.name}, seed $seed"
        private val random = Random(seed)
        private val test = TestScope()
        private val first = history.minutes.first().start
        private val length = history.minutes.last().start - first - FAULTY_TIME - QUIET_TIME
        private val begin = first + random.nextLong(2, length.inWholeSeconds).seconds
        private var wentBack: String? = null
        private val isFaulty get() = now() < begin + FAULTY_TIME

        override fun now(): Instant = begin + test.testScheduler.currentTime.milliseconds

        private fun chance(percent: Int) = isFaulty && random.nextInt(100) < percent

        private fun official(until: Instant): List<CandleUpdate> {
            val finished = history.minutes.filter { it.start + 1.minutes <= until }
            return finished + listOfNotNull(history.partOf(minuteOf(until), until))
        }

        private val source =
            object : CandleSource {
                override suspend fun get(address: String): CandleReply {
                    val reply = replyText(official(now()).takeLast(300))
                    delay(random.nextLong(if (chance(10)) 12_000 else 800).milliseconds)
                    return when {
                        chance(10) -> CandleReply.Failed
                        chance(5) -> CandleReply.Ok(reply.dropLast(reply.length / 3))
                        chance(3) -> CandleReply.Refused(429, 7.seconds)
                        else -> CandleReply.Ok(reply)
                    }
                }
            }

        private val socket =
            object : Socket {
                private var tradeId = 0L

                override fun connect(
                    address: String,
                    send: Flow<String>,
                ): Flow<SocketEvent> =
                    flow {
                        emit(SocketEvent.Open)
                        var before = now()
                        val sent = mutableListOf<CandleUpdate>()
                        while (!chance(2)) {
                            delay(
                                random
                                    .nextLong(
                                        1_000,
                                        if (chance(5)) 9_000 else 2_500,
                                    ).milliseconds,
                            )
                            emit(SocketEvent.Text(trade(id = "${++tradeId}")))
                            val updates = updatesBetween(before, now())
                            before = now()
                            sent += updates
                            val late = sent.takeLast(20).filter { chance(3) }
                            for (update in updates.filterNot { chance(4) } + late) {
                                emit(SocketEvent.Text(messageText(update)))
                            }
                        }
                        emit(SocketEvent.Closed)
                    }
            }

        private fun updatesBetween(
            from: Instant,
            until: Instant,
        ): List<CandleUpdate> =
            history.minutes.filter {
                it.start + 1.minutes > from && it.start + 1.minutes <= until
            } +
                listOfNotNull(history.partOf(minuteOf(until), until))

        fun run() {
            val network = TestNetwork()
            val dispatcher = StandardTestDispatcher(test.testScheduler)
            val time = test.testScheduler.timeSource
            val live = LivePrice(socket, network, time, dispatcher, random, SYMBOL)
            val chart =
                ChartData(source, TestStore(), live, network, dispatcher, this, random, SYMBOL)
            chart.changeInterval("1m")
            live.enterForeground()
            chart.show()
            test.backgroundScope.launch(UnconfinedTestDispatcher(test.testScheduler)) {
                var last: CandleUpdate? = null
                chart.candles.collect { candles ->
                    val newest = candles.lastOrNull() ?: return@collect
                    checkNeverBack(last, newest)
                    last = newest
                }
            }
            test.advanceTimeBy(FAULTY_TIME + QUIET_TIME)
            test.runCurrent()
            assertNull(wentBack)
            checkEnd(chart)
            chart.hide()
            live.enterBackground()
            test.runCurrent()
        }

        private fun checkNeverBack(
            last: CandleUpdate?,
            newest: CandleUpdate,
        ) {
            if (last == null) return
            val isSame = newest.start == last.start && newest.trades >= last.trades
            val isBack = newest.start <= last.start && !isSame
            // An error thrown here would be lost, because it is in the background of the test.
            if (isBack) wentBack = wentBack ?: "$label: $newest after $last"
        }

        private fun checkEnd(chart: ChartData) {
            val candles = chart.candles.value
            val finished = candles.dropLast(1)
            val expected =
                history.minutes.filter {
                    it.start in
                        candles.first().start..finished.last().start
                }
            assertEquals(expected, finished, label)
            assertEquals(ChartState.Ready, chart.state.value, label)
            val newestAtBinance = official(now()).last().start
            assertTrue(candles.last().start >= newestAtBinance - 1.minutes, "$label: too old")
        }
    }
}
