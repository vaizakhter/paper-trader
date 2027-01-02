package io.github.vaizakhter.papertrader.chart

import io.github.vaizakhter.papertrader.money.Region
import io.github.vaizakhter.papertrader.money.timeText
import kotlin.time.Instant

sealed interface InformationLine {
    data class Candle(
        val texts: CrosshairTexts,
    ) : InformationLine

    data class Refreshing(
        val updated: String,
    ) : InformationLine

    data class CouldNotRefresh(
        val updated: String,
    ) : InformationLine
}

fun ChartView.informationLine(
    state: ChartState,
    updatedAt: Instant?,
    size: ChartSize,
    region: Region,
): InformationLine? {
    crosshairTexts(size, region)?.let { return InformationLine.Candle(it) }
    val updated = timeText(updatedAt ?: return null, region)
    return when (state) {
        ChartState.Refreshing -> InformationLine.Refreshing(updated)
        ChartState.Outdated -> InformationLine.CouldNotRefresh(updated)
        ChartState.Hidden, ChartState.Loading, ChartState.Ready, ChartState.Failed -> null
    }
}
