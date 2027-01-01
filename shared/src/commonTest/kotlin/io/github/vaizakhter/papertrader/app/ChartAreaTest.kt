package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.price.PriceStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

class ChartAreaTest {
    // Source: the five tabs of C-2 in their order.
    @Test
    fun `C-2 the five tabs are 1m 15m 1h 4h and 1d`() {
        assertEquals(
            listOf(
                TimeTab.OneMinute,
                TimeTab.FifteenMinutes,
                TimeTab.OneHour,
                TimeTab.FourHours,
                TimeTab.OneDay,
            ),
            TimeTab.entries,
        )
    }

    @Test
    fun `C-2 the chosen tab at the start is 15m`() {
        assertEquals(TimeTab.FifteenMinutes, START_TAB)
    }

    @Test
    fun `C-39 the chart keeps its tab and does not fade while the price is live`() {
        assertEquals(
            ChartArea(TimeTab.OneHour, isFaded = false),
            chartArea(TimeTab.OneHour, PriceStatus.Live),
        )
    }

    @Test
    fun `C-39 the chart fades for every status that is not live`() {
        val notLive =
            listOf(
                PriceStatus.Connecting,
                PriceStatus.Waiting,
                PriceStatus.Reconnecting,
                PriceStatus.Offline,
                PriceStatus.Busy(1.seconds),
            )

        assertEquals(notLive.map { true }, notLive.map { chartArea(START_TAB, it).isFaded })
    }
}
