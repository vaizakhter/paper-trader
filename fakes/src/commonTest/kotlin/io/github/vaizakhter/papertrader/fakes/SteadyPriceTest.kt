package io.github.vaizakhter.papertrader.fakes

import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.price.LivePrice
import io.github.vaizakhter.papertrader.price.PriceStatus
import io.github.vaizakhter.papertrader.price.ShownPrice
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class SteadyPriceTest {
    // A price is live for 10 s (L-3). $51,075.05 is from "Worked money examples".
    @Test
    fun `F-91 the price of a scenario stays live and also after a new connection`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val steady = SteadyPrice(dispatcher)
            val time = testScheduler.timeSource
            val live =
                LivePrice(steady.socket, FakeNetwork(), time, dispatcher, Random(1), "btcusdt")

            live.enterForeground()
            advanceTimeBy(25.seconds)
            val first = live.shown.value
            live.enterBackground()
            advanceTimeBy(1.seconds)
            live.enterForeground()
            advanceTimeBy(25.seconds)
            val second = live.shown.value
            live.enterBackground()
            steady.close()

            val expected = ShownPrice(PriceStatus.Live, Price(5_107_505))
            assertEquals(listOf(expected, expected), listOf(first, second))
        }
}
