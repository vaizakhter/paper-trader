package io.github.vaizakhter.papertrader.price

import io.github.vaizakhter.papertrader.money.Price
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class PriceEventTest {
    private val live = PriceMemory(PriceState.Live(Price(5_107_505)), 3, 100, since = 60.seconds)

    // 2.2: `Timeout` is 10 s since entering the state, or in `Live` since the last good price.
    @Test
    fun `2_2 a Timeout before the 10 s are over changes nothing`() {
        for (state in listOf(PriceState.Connecting, PriceState.Waiting, live.state)) {
            val memory = live.copy(state = state)

            assertEquals(memory, next(memory, PriceEvent.Timeout, 69_999.milliseconds))
            assertEquals(
                PriceState.Disconnected,
                next(memory, PriceEvent.Timeout, 70.seconds).state,
            )
        }
    }

    // 2.2: `RetryDue` never fires before a 429 or 418 wait ends.
    @Test
    fun `2_2 a RetryDue before the wait of Binance ends changes nothing`() {
        val asked =
            live.copy(state = PriceState.Disconnected, askedToWaitUntil = 100.seconds)

        assertEquals(asked, next(asked, PriceEvent.RetryDue, 99_999.milliseconds))
        assertEquals(
            PriceState.Connecting,
            next(asked, PriceEvent.RetryDue, 100.seconds).state,
        )
    }

    // 2.8: the main WebSocket and the combined stream. The chart starts on 15m.
    @Test
    fun `2_8 the address has the trades and the 15m candles of the symbol`() {
        assertEquals(
            "wss://data-stream.binance.vision/stream" +
                "?streams=ethusdt@aggTrade/ethusdt@kline_15m",
            streamAddress("ethusdt"),
        )
    }
}
