package io.github.vaizakhter.papertrader.price

import io.github.vaizakhter.papertrader.money.Price
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

class NetworkReturnTest {
    private val now = 65.seconds
    private val live =
        PriceMemory(PriceState.Live(Price(5_107_505)), 3, lastTradeId = 100, since = 60.seconds)

    // L-16: nothing connects in background. 2.2: `Waiting` and `Live` have a working connection.
    // L-19: the other two try at once, with a new connection.
    private val connectsAgain =
        mapOf(
            PriceState.Stopped to false,
            PriceState.Connecting to true,
            PriceState.Waiting to false,
            live.state to false,
            PriceState.Disconnected to true,
        )

    @Test
    fun `L-19 a returning network connects only in Connecting and Disconnected`() {
        for ((state, connects) in connectsAgain) {
            val memory = live.copy(state = state)

            val after = networkReturns(memory, now)

            if (connects) {
                assertEquals(PriceState.Connecting, after.state, "$state")
                assertEquals(4, after.connection, "$state")
                assertEquals(now, after.since, "$state")
            } else {
                assertEquals(memory, after, "$state")
            }
        }
    }

    // L-20: a returning network does not shorten the wait.
    @Test
    fun `L-20 a returning network changes nothing in any state while Binance asks to wait`() {
        for (state in connectsAgain.keys) {
            val memory = live.copy(state = state, askedToWaitUntil = now + 1.seconds)

            assertEquals(memory, networkReturns(memory, now), "$state")
        }
    }
}
