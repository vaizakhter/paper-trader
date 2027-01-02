package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.price.PriceStatus

enum class TimeTab(
    internal val interval: String,
) {
    OneMinute("1m"),
    FifteenMinutes("15m"),
    OneHour("1h"),
    FourHours("4h"),
    OneDay("1d"),
}

data class ChartArea(
    val tab: TimeTab,
    val isFaded: Boolean,
)

internal val START_TAB = TimeTab.FifteenMinutes

internal fun chartArea(
    tab: TimeTab,
    status: PriceStatus,
): ChartArea = ChartArea(tab, isFaded = status != PriceStatus.Live)
