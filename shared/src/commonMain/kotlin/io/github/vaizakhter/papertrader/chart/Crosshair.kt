package io.github.vaizakhter.papertrader.chart

import io.github.vaizakhter.papertrader.money.DOLLAR_SIGN
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Region
import io.github.vaizakhter.papertrader.money.dateText
import io.github.vaizakhter.papertrader.money.dayText
import io.github.vaizakhter.papertrader.money.priceText
import io.github.vaizakhter.papertrader.money.spokenUsd
import io.github.vaizakhter.papertrader.money.timeText
import io.github.vaizakhter.papertrader.price.CandleUpdate
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.time.Duration

data class CrosshairTexts(
    val time: String,
    val open: String,
    val high: String,
    val low: String,
    val close: String,
)

fun ChartView.crosshairTexts(
    size: ChartSize,
    region: Region,
): CrosshairTexts? {
    val finger = touch as? ChartTouch.Crosshair ?: return null
    val candle = candleAt(finger.x / size.width) ?: return null
    return CrosshairTexts(
        time = crosshairTime(candle, region),
        open = wholeDollars(candle.open, region),
        high = wholeDollars(candle.high, region),
        low = wholeDollars(candle.low, region),
        close = wholeDollars(candle.close, region),
    )
}

private fun ChartView.candleAt(share: Double): CandleUpdate? {
    if (candles.isEmpty()) return null
    val shown = window.shown(candles.size)
    val onScreen = floor(window.first).toInt()..<ceil(window.first + shown).toInt()
    return candles[floor(window.first + share * shown).toInt().coerceIn(onScreen)]
}

private fun crosshairTime(
    candle: CandleUpdate,
    region: Region,
): String =
    when (candle.interval) {
        DAY_INTERVAL -> dateText(candle.start, region.copy(offsetAt = { Duration.ZERO }))
        "1h", "4h" -> "${dayText(candle.start, region)}, ${timeText(candle.start, region)}"
        else -> timeText(candle.start, region)
    }

private fun wholeDollars(
    price: Price,
    region: Region,
): String = DOLLAR_SIGN + withoutCents(price, region)

internal fun withoutCents(
    price: Price,
    region: Region,
): String = spokenUsd(priceText(price, region)).dollars
