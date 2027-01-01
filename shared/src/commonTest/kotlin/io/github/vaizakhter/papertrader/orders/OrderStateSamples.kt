package io.github.vaizakhter.papertrader.orders

import io.github.vaizakhter.papertrader.money.Amount
import io.github.vaizakhter.papertrader.money.Balances
import io.github.vaizakhter.papertrader.money.Cents
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Satoshis
import io.github.vaizakhter.papertrader.money.Side
import io.github.vaizakhter.papertrader.orders.OrderEvent.Confirm
import io.github.vaizakhter.papertrader.orders.OrderEvent.Review
import io.github.vaizakhter.papertrader.orders.OrderEvent.RuleFailed
import io.github.vaizakhter.papertrader.orders.OrderEvent.SaveFailed
import io.github.vaizakhter.papertrader.orders.OrderEvent.SaveOK
import io.github.vaizakhter.papertrader.orders.OrderEvent.SaveUnknown
import io.github.vaizakhter.papertrader.orders.OrderState.Blocked
import io.github.vaizakhter.papertrader.orders.OrderState.ConfirmOff
import io.github.vaizakhter.papertrader.orders.OrderState.Confirming
import io.github.vaizakhter.papertrader.orders.OrderState.Empty
import io.github.vaizakhter.papertrader.orders.OrderState.Filled
import io.github.vaizakhter.papertrader.orders.OrderState.Invalid
import io.github.vaizakhter.papertrader.orders.OrderState.Ready
import io.github.vaizakhter.papertrader.orders.OrderState.Rejected
import io.github.vaizakhter.papertrader.orders.OrderState.Submitting
import io.github.vaizakhter.papertrader.orders.OrderState.Unknown
import io.github.vaizakhter.papertrader.orders.TicketEvent.Cancel
import io.github.vaizakhter.papertrader.orders.TicketEvent.Dismiss
import io.github.vaizakhter.papertrader.orders.TicketEvent.InputCleared
import io.github.vaizakhter.papertrader.orders.TicketEvent.InputInvalid
import io.github.vaizakhter.papertrader.orders.TicketEvent.InputValid
import io.github.vaizakhter.papertrader.orders.TicketEvent.PriceFresh
import io.github.vaizakhter.papertrader.orders.TicketEvent.PriceStale
import io.github.vaizakhter.papertrader.storage.OrderRequest
import io.github.vaizakhter.papertrader.storage.Outcome
import io.github.vaizakhter.papertrader.storage.Reason
import io.github.vaizakhter.papertrader.storage.SavedOrder
import kotlin.time.Instant

internal fun market(
    price: Long,
    usd: Long = 0,
    btc: Long = 0,
) = Market(Price(price), Balances(Cents(usd), Satoshis(btc)))

internal fun btcInput(
    side: Side,
    satoshis: Long,
    wholeBalance: Boolean = false,
) = OrderInput(side, Amount.Btc(Satoshis(satoshis)), wholeBalance)

internal fun OrderInput.withKey(id: String) = OrderRequest(id, side, amount, wholeBalance)

// 0.1 BTC costs $5,107.51 at $51,075.05 and $6,100.00 at $61,000.00 (F-15).
internal val input = btcInput(Side.Buy, 10_000_000)
internal val otherInput = btcInput(Side.Buy, 4_000_000)
internal val order = input.withKey("key-1")
internal val fits = market(price = 5_107_505, usd = 600_000)
internal val tooExpensive = market(price = 6_100_000, usd = 600_000)

internal val savedOrder =
    SavedOrder(
        number = 7,
        id = order.id,
        side = order.side,
        asked = order.amount,
        at = Instant.parse("2026-12-31T14:32:08Z"),
        outcome =
            Outcome.Filled(
                usd = Cents(510_751),
                btc = Satoshis(10_000_000),
                price = Price(5_107_505),
                usdAfter = Cents(89_249),
                btcAfter = Satoshis(10_000_000),
            ),
    )

internal val sampleStates =
    listOf(
        Empty,
        Invalid(input = null, reason = null),
        Invalid(input, Reason.PriceMoved),
        Blocked(input),
        Ready(input),
        Confirming(order),
        ConfirmOff(order, Reason.PriceLost),
        ConfirmOff(order, Reason.PriceMoved),
        ConfirmOff(order, Reason.UnderMinimum),
        Submitting(order, Price(5_107_505)),
        Submitting(order, price = null),
        Filled(savedOrder),
        Rejected(order, Reason.PriceMoved),
        Rejected(order, Reason.SaveFailed),
        Unknown(order),
    )

internal val sampleEvents =
    listOf(
        InputCleared,
        InputInvalid(input = null, reason = null),
        InputInvalid(otherInput, Reason.UnderMinimum),
        InputValid(otherInput, fits),
        InputValid(otherInput, market = null),
        PriceFresh(fits),
        PriceFresh(tooExpensive),
        PriceStale,
        Review("key-2"),
        Confirm(Price(5_107_505)),
        Confirm(price = null),
        Cancel,
        SaveOK(savedOrder),
        SaveFailed,
        SaveUnknown,
        RuleFailed(Reason.UnderMinimum),
        Dismiss(keepsAmount = false, fits),
        Dismiss(keepsAmount = true, fits),
        Dismiss(keepsAmount = true, tooExpensive),
        Dismiss(keepsAmount = true, market = null),
    )

internal fun nameOf(state: OrderState): String =
    when (state) {
        Empty -> "Empty"
        is Invalid -> "Invalid"
        is Blocked -> "Blocked"
        is Ready -> "Ready"
        is Confirming -> "Confirming"
        is ConfirmOff -> "ConfirmOff"
        is Submitting -> "Submitting"
        is Filled -> "Filled"
        is Rejected -> "Rejected"
        is Unknown -> "Unknown"
    }

internal fun nameOf(event: OrderEvent): String =
    when (event) {
        InputCleared -> "InputCleared"
        is InputInvalid -> "InputInvalid"
        is InputValid -> "InputValid"
        is PriceFresh -> "PriceFresh"
        PriceStale -> "PriceStale"
        is Review -> "Review"
        is Confirm -> "Confirm"
        Cancel -> "Cancel"
        is SaveOK -> "SaveOK"
        SaveFailed -> "SaveFailed"
        SaveUnknown -> "SaveUnknown"
        is RuleFailed -> "RuleFailed"
        is Dismiss -> "Dismiss"
    }
