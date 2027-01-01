package io.github.vaizakhter.papertrader.orders

import io.github.vaizakhter.papertrader.money.Price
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
import io.github.vaizakhter.papertrader.orders.TicketEvent.InputInvalid
import io.github.vaizakhter.papertrader.orders.TicketEvent.InputValid
import io.github.vaizakhter.papertrader.orders.TicketEvent.PriceFresh
import io.github.vaizakhter.papertrader.orders.TicketEvent.PriceStale
import io.github.vaizakhter.papertrader.storage.Reason
import kotlin.test.Test
import kotlin.test.assertEquals

internal class OrderStatesTest {
    // 0.0001 BTC is $5.00 at $50,000.00, and $4.99 at one cent less (F-15).
    private val small = btcInput(Side.Sell, 10_000)
    private val atMinimum = market(price = 5_000_000, btc = 20_000)
    private val underMinimum = market(price = 4_999_999, btc = 20_000)

    private fun assertNext(
        expected: OrderState,
        state: OrderState,
        event: OrderEvent,
    ) = assertEquals(expected, nextOrderState(state, event), "$event in $state")

    @Test
    fun `SM-5 every event in every state gives the state in the table`() {
        for (state in sampleStates) {
            for (event in sampleEvents) {
                val next = nextOrderState(state, event)

                assertEquals(expectedName(state, event), nameOf(next), "$event in $state")
            }
        }
    }

    @Test
    fun `SM-5 an ignored event changes nothing at all`() {
        for (state in sampleStates) {
            for (event in sampleEvents.filter { cell(nameOf(state), nameOf(it)) == listOf("-") }) {
                assertNext(state, state, event)
            }
        }
    }

    @Test
    fun `SM-5 typing replaces the amount`() {
        for (state in listOf(Empty, Invalid(input, Reason.PriceMoved), Ready(input))) {
            assertNext(Ready(otherInput), state, InputValid(otherInput, fits))
        }
        for (state in listOf(
            Empty,
            Invalid(input, Reason.PriceMoved),
            Blocked(input),
            Ready(input),
        )) {
            assertNext(Blocked(otherInput), state, InputValid(otherInput, market = null))
        }
        for (state in listOf(
            Empty,
            Invalid(input, Reason.PriceMoved),
            Blocked(input),
            Ready(input),
        )) {
            val invalid = Invalid(otherInput, Reason.UnderMinimum)
            assertNext(invalid, state, InputInvalid(otherInput, Reason.UnderMinimum))
            assertNext(Invalid(null, null), state, InputInvalid(null, null))
        }
    }

    @Test
    fun `SM-5 a new price checks the kept amount against balance and minimum`() {
        val cases =
            listOf(
                Triple(input, market(5_107_505, usd = 510_751), null),
                Triple(input, market(5_107_505, usd = 510_750), Reason.PriceMoved),
                Triple(small, atMinimum, null),
                Triple(small, underMinimum, Reason.UnderMinimum),
                Triple(small.copy(wholeBalance = true), underMinimum, null),
                // $4.90 with $1.00 left, and $4.99 with no BTC left: the minimum comes first.
                Triple(
                    btcInput(Side.Buy, 10_000),
                    market(4_900_000, usd = 100),
                    Reason.UnderMinimum,
                ),
                Triple(small, market(4_999_999), Reason.UnderMinimum),
                Triple(btcInput(Side.Sell, 20_001), atMinimum, Reason.PriceMoved),
                Triple(btcInput(Side.Sell, 1, wholeBalance = true), atMinimum, Reason.TooSmall),
            )
        for ((asked, market, reason) in cases) {
            val ticket = if (reason == null) Ready(asked) else Invalid(asked, reason)
            for (state in listOf(Invalid(asked, Reason.PriceMoved), Blocked(asked), Ready(asked))) {
                assertNext(ticket, state, PriceFresh(market))
            }
            val key = asked.withKey("key-1")
            val popup = if (reason == null) Confirming(key) else ConfirmOff(key, reason)
            for (state in listOf(Confirming(key), ConfirmOff(key, Reason.PriceLost))) {
                assertNext(popup, state, PriceFresh(market))
            }
            val kept = Dismiss(keepsAmount = true, market)
            assertNext(ticket, Rejected(key, Reason.SaveFailed), kept)
        }
    }

    @Test
    fun `SM-5 leaving Live keeps the amount and turns Confirm off`() {
        val off = ConfirmOff(order, Reason.PriceLost)
        assertNext(Blocked(input), Ready(input), PriceStale)
        assertNext(off, Confirming(order), PriceStale)
        assertNext(off, ConfirmOff(order, Reason.PriceMoved), PriceStale)
    }

    @Test
    fun `F-67 the popup adds the key and changes nothing else`() {
        for (asked in listOf(input, small.copy(wholeBalance = true))) {
            val key = asked.withKey("key-2")

            assertNext(Confirming(key), Ready(asked), Review("key-2"))
            assertNext(
                Submitting(key, Price(5_107_505)),
                Confirming(key),
                Confirm(Price(5_107_505)),
            )
            assertNext(Submitting(key, null), Confirming(key), Confirm(null))
        }
    }

    @Test
    fun `F-53 Cancel keeps the amount`() {
        for (asked in listOf(input, small.copy(wholeBalance = true))) {
            val key = asked.withKey("key-1")

            assertNext(Ready(asked), Confirming(key), Cancel)
            assertNext(Blocked(asked), ConfirmOff(key, Reason.PriceLost), Cancel)
            for (reason in listOf(Reason.PriceMoved, Reason.UnderMinimum, Reason.TooSmall)) {
                assertNext(Invalid(asked, reason), ConfirmOff(key, reason), Cancel)
            }
        }
    }

    @Test
    fun `SM-5 a result keeps the order and its reason`() {
        for (state in listOf(Submitting(order, Price(5_107_505)), Unknown(order))) {
            assertNext(Filled(savedOrder), state, SaveOK(savedOrder))
            assertNext(Rejected(order, Reason.SaveFailed), state, SaveFailed)
            assertNext(Unknown(order), state, SaveUnknown)
        }
        for (reason in Reason.entries - Reason.SaveFailed) {
            val rejected = Rejected(order, reason)
            assertNext(rejected, Submitting(order, Price(5_107_505)), RuleFailed(reason))
            assertNext(rejected, Unknown(order), RuleFailed(reason))
        }
    }

    @Test
    fun `SM-5 Try again keeps the amount and Close does not`() {
        for (asked in listOf(input, small.copy(wholeBalance = true))) {
            val rejected = Rejected(asked.withKey("key-1"), Reason.PriceLost)

            assertNext(Blocked(asked), rejected, Dismiss(keepsAmount = true, market = null))
            assertNext(Empty, rejected, Dismiss(keepsAmount = false, market = null))
        }
    }
}
