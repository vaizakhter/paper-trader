package io.github.vaizakhter.papertrader.orders

import io.github.vaizakhter.papertrader.money.Amount
import io.github.vaizakhter.papertrader.money.Cents
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Satoshis
import io.github.vaizakhter.papertrader.money.Side
import io.github.vaizakhter.papertrader.storage.OrderPage
import io.github.vaizakhter.papertrader.storage.Outcome
import io.github.vaizakhter.papertrader.storage.Reason
import io.github.vaizakhter.papertrader.storage.SavedOrder
import kotlin.time.Instant

private val filled =
    Outcome.Filled(
        usd = Cents(50_000),
        btc = Satoshis(978_951),
        price = Price(5_107_505),
        usdAfter = Cents(950_000),
        btcAfter = Satoshis(978_951),
    )

internal fun savedOrder(
    number: Long,
    side: Side = Side.Buy,
    isFilled: Boolean = true,
): SavedOrder =
    SavedOrder(
        number = number,
        id = "order-$number",
        side = side,
        asked = Amount.Usd(Cents(50_000)),
        at = Instant.parse("2026-12-31T14:32:08Z"),
        outcome = if (isFilled) filled else Outcome.NotFilled(Reason.PriceMoved),
    )

internal fun savedOrders(numbers: LongProgression): List<SavedOrder> =
    numbers.map { savedOrder(it) }

internal fun page(
    numbers: LongProgression,
    hasMore: Boolean,
) = OrderPage(savedOrders(numbers), hasMore, hasAnyOrder = true)

internal fun emptyPage(hasAnyOrder: Boolean) =
    OrderPage(emptyList(), hasMore = false, hasAnyOrder = hasAnyOrder)
