package io.github.vaizakhter.papertrader.fakes

import io.github.vaizakhter.papertrader.chart.CandleReply
import io.github.vaizakhter.papertrader.chart.CandleStore
import io.github.vaizakhter.papertrader.chart.ChartData
import io.github.vaizakhter.papertrader.chart.ChartState
import io.github.vaizakhter.papertrader.chart.SavedCandles
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.price.CandleUpdate
import io.github.vaizakhter.papertrader.price.LivePrice
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class SteadyCandlesTest {
    @Test
    fun `F-91 a scenario loads 300 candles that end at the steady price`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val network = FakeNetwork()
            val live =
                LivePrice(
                    FakeSocket(),
                    network,
                    testScheduler.timeSource,
                    dispatcher,
                    Random(1),
                    "btcusdt",
                )
            val clock =
                object : Clock {
                    override fun now() = Instant.parse("2026-12-31T14:32:08Z")
                }
            val source = SteadyCandles(clock)
            val chart =
                ChartData(
                    source,
                    NothingSaved,
                    live,
                    network,
                    dispatcher,
                    clock,
                    Random(1),
                    "btcusdt",
                )

            chart.show()
            runCurrent()

            assertEquals(ChartState.Ready, chart.state.value)
            assertEquals(300, chart.candles.value.size)
            assertEquals(
                Price(5_107_505),
                chart.candles.value
                    .last()
                    .close,
            )
            chart.hide()
            runCurrent()
        }

    @Test
    fun `F-91 a scenario has candles of the interval that the chart asks for`() =
        runTest {
            val clock =
                object : Clock {
                    override fun now() = Instant.parse("2026-12-31T14:32:08Z")
                }

            val reply = SteadyCandles(clock).get("klines?symbol=BTCUSDT&interval=1h&limit=300")

            // 14:00 and 13:00 on 31 December 2026 (UTC).
            val starts =
                (reply as CandleReply.Ok)
                    .text
                    .removePrefix("[")
                    .split(", [")
                    .takeLast(2)
                    .map { it.removePrefix("[").substringBefore(',') }
            assertEquals(listOf("1798722000000", "1798725600000"), starts)
        }
}

private object NothingSaved : CandleStore {
    override suspend fun read(interval: String): SavedCandles? = null

    override suspend fun save(
        interval: String,
        candles: List<CandleUpdate>,
        fetchedAt: Instant,
    ) = true
}
