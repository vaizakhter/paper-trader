package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.price.PriceStatus

enum class TimeTab { OneMinute, FifteenMinutes, OneHour, FourHours, OneDay }

data class ChartArea(
    val tab: TimeTab,
    val isFaded: Boolean,
)

internal val START_TAB = TimeTab.FifteenMinutes

internal fun chartArea(
    tab: TimeTab,
    status: PriceStatus,
): ChartArea = ChartArea(tab, isFaded = status != PriceStatus.Live)
