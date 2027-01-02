package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.price.PriceStatus
import io.github.vaizakhter.papertrader.price.ShownPrice

enum class PriceDirection { Up, Down }

internal fun directionAfter(
    current: PriceDirection?,
    before: ShownPrice,
    after: ShownPrice,
): PriceDirection? {
    val old = before.lastPrice?.cents
    val new = after.lastPrice?.cents
    return when {
        after.status != PriceStatus.Live -> null
        old == null || new == null || new == old -> current
        new > old -> PriceDirection.Up
        else -> PriceDirection.Down
    }
}
