package io.github.vaizakhter.papertrader.orders

import io.github.vaizakhter.papertrader.money.Amount
import io.github.vaizakhter.papertrader.money.AmountUnit
import io.github.vaizakhter.papertrader.money.Balances
import io.github.vaizakhter.papertrader.money.Cents
import io.github.vaizakhter.papertrader.money.Region
import io.github.vaizakhter.papertrader.money.Satoshis
import io.github.vaizakhter.papertrader.money.Side
import io.github.vaizakhter.papertrader.money.unitedStates
import kotlin.test.assertEquals

internal fun usd(cents: Long): Amount = Amount.Usd(Cents(cents))

internal fun btc(satoshis: Long): Amount = Amount.Btc(Satoshis(satoshis))

internal fun balances(
    usd: Long = 0,
    btc: Long = 0,
) = Balances(Cents(usd), Satoshis(btc))

internal fun emptyTicket(
    unit: AmountUnit,
    side: Side = Side.Buy,
) = Ticket(side, unit, Entry.Nothing)

internal fun typed(
    text: String,
    unit: AmountUnit = AmountUnit.Usd,
    side: Side = Side.Buy,
    region: Region = unitedStates,
): Ticket = emptyTicket(unit, side).type(text, region)

internal fun Ticket.amount(): Amount? =
    when (val entry = entry) {
        Entry.Nothing -> null
        is Entry.Typed -> entry.amount
        is Entry.Part -> entry.amount
    }

internal fun Ticket.text(): String? =
    when (val entry = entry) {
        Entry.Nothing -> null
        is Entry.Typed -> entry.text
        is Entry.Part -> null
    }

internal fun assertRefused(
    ticket: Ticket,
    message: String? = null,
) {
    assertEquals(null, ticket.amount(), message)
    assertEquals(TicketEvent.InputInvalid(null, null), ticket.event(market = null), message)
}
