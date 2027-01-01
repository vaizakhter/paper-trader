package io.github.vaizakhter.papertrader.orders

import io.github.vaizakhter.papertrader.money.Amount
import io.github.vaizakhter.papertrader.money.AmountUnit
import io.github.vaizakhter.papertrader.money.Balances
import io.github.vaizakhter.papertrader.money.Cents
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.QUARTERS_IN_ALL
import io.github.vaizakhter.papertrader.money.Quote
import io.github.vaizakhter.papertrader.money.Region
import io.github.vaizakhter.papertrader.money.Satoshis
import io.github.vaizakhter.papertrader.money.Side
import io.github.vaizakhter.papertrader.money.amountText
import io.github.vaizakhter.papertrader.money.quartersOf
import io.github.vaizakhter.papertrader.money.quote
import io.github.vaizakhter.papertrader.money.readPasted
import io.github.vaizakhter.papertrader.money.readTyped

enum class Share(
    internal val quarters: Int,
) {
    Quarter(quarters = 1),
    Half(quarters = 2),
    ThreeQuarters(quarters = 3),
    Max(quarters = QUARTERS_IN_ALL),
}

internal data class Ticket(
    val side: Side,
    val unit: AmountUnit,
    val entry: Entry,
)

internal sealed interface Entry {
    data object Nothing : Entry

    data class Typed(
        val text: String,
        val amount: Amount?,
    ) : Entry

    data class Part(
        val share: Share,
        val amount: Amount,
    ) : Entry
}

internal fun openTicket(side: Side) = Ticket(side, AmountUnit.Usd, Entry.Nothing)

internal fun Ticket.type(
    text: String,
    region: Region,
): Ticket {
    if (text.isNotBlank() && hasRefusedPaste(region)) {
        return copy(entry = pasted(text, unit, region))
    }
    val kept = digitsAndPoint(text, region)
    if (kept.isEmpty()) return copy(entry = Entry.Nothing)
    return copy(entry = Entry.Typed(kept, readTyped(kept, unit, region)))
}

internal fun Ticket.paste(
    text: String,
    region: Region,
): Ticket = if (text.isBlank()) this else copy(entry = pasted(text, unit, region))

internal fun Ticket.switchSide(side: Side): Ticket =
    if (side == this.side) this else copy(side = side, entry = Entry.Nothing)

internal fun Ticket.switchUnit(
    unit: AmountUnit,
    price: Price,
    region: Region,
): Ticket {
    if (unit == this.unit) return this
    val newEntry =
        when (entry) {
            Entry.Nothing,
            is Entry.Part,
            -> {
                entry
            }

            is Entry.Typed -> {
                if (entry.amount == null) {
                    pasted(entry.text, unit, region)
                } else {
                    val converted =
                        inOtherUnit(sideRoundingDown(entry.amount), entry.amount, price)
                            ?: return this
                    Entry.Typed(fieldText(converted, region), converted)
                }
            }
        }
    return copy(unit = unit, entry = newEntry)
}

internal fun Ticket.choose(
    share: Share,
    balances: Balances,
): Ticket {
    val amount =
        when (side) {
            Side.Buy -> Amount.Usd(Cents(quartersOf(balances.usd.value, share.quarters)))
            Side.Sell -> Amount.Btc(Satoshis(quartersOf(balances.btc.value, share.quarters)))
        }
    val isZero = amount == Amount.Usd(Cents(0)) || amount == Amount.Btc(Satoshis(0))
    return if (isZero) this else copy(entry = Entry.Part(share, amount))
}

internal fun Ticket.changeRegion(
    from: Region,
    to: Region,
): Ticket =
    when (entry) {
        Entry.Nothing,
        is Entry.Part,
        -> {
            this
        }

        is Entry.Typed -> {
            val text = entry.text.replace(from.decimalPoint, to.decimalPoint)
            copy(entry = entry.copy(text = text))
        }
    }

internal fun Ticket.event(market: Market?): TicketEvent =
    when (entry) {
        Entry.Nothing -> {
            TicketEvent.InputCleared
        }

        is Entry.Typed -> {
            if (entry.amount == null) {
                TicketEvent.InputInvalid(input = null, reason = null)
            } else {
                TicketEvent.InputValid(
                    OrderInput(side, entry.amount, wholeBalance = false),
                    market,
                )
            }
        }

        is Entry.Part -> {
            val wholeBalance = side == Side.Sell && entry.share == Share.Max
            TicketEvent.InputValid(OrderInput(side, entry.amount, wholeBalance), market)
        }
    }

private fun Ticket.hasRefusedPaste(region: Region): Boolean =
    entry is Entry.Typed &&
        entry.amount == null &&
        entry.text != digitsAndPoint(entry.text, region)

private fun pasted(
    text: String,
    unit: AmountUnit,
    region: Region,
): Entry.Typed {
    val amount = readPasted(text, unit, region)
    return Entry.Typed(if (amount == null) text else digitsAndPoint(text, region), amount)
}

private fun digitsAndPoint(
    text: String,
    region: Region,
): String = text.filter { it.isDigit() || it == region.decimalPoint }

internal fun fieldText(
    amount: Amount,
    region: Region,
): String = digitsAndPoint(amountText(amount, region), region)

// A unit switch always rounds down (F-48), whichever side the ticket has.
private fun sideRoundingDown(amount: Amount): Side =
    when (amount) {
        is Amount.Usd -> Side.Buy
        is Amount.Btc -> Side.Sell
    }

internal fun inOtherUnit(
    side: Side,
    amount: Amount,
    price: Price,
): Amount? =
    when (amount) {
        is Amount.Usd -> {
            when (val quote = quote(side, amount, price)) {
                is Quote.Ok -> Amount.Btc(quote.btc)
                Quote.TooSmall -> Amount.Btc(Satoshis(0))
                Quote.Overflow -> null
            }
        }

        is Amount.Btc -> {
            when (val quote = quote(side, amount, price)) {
                is Quote.Ok -> Amount.Usd(quote.usd)
                Quote.TooSmall -> Amount.Usd(Cents(0))
                Quote.Overflow -> null
            }
        }
    }
