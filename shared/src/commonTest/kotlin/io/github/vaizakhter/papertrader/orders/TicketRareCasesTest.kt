package io.github.vaizakhter.papertrader.orders

import io.github.vaizakhter.papertrader.money.AmountUnit
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Side
import io.github.vaizakhter.papertrader.money.germany
import io.github.vaizakhter.papertrader.money.unitedStates
import kotlin.test.Test
import kotlin.test.assertEquals

private val price = Price(5_107_505)

/** The rare cases of decision 6 in the design of add-trading. */
class TicketRareCasesTest {
    @Test
    fun `F-50 a second decimal point stays in the text and is no amount`() {
        for (text in listOf("1.2.3", "1..", "..5")) {
            assertEquals(Entry.Typed(text, null), typed(text).entry)
        }
    }

    @Test
    fun `F-10 a share that rounds down to 0 changes nothing`() {
        // 1 x 3 / 4 = 0.75, 1 x 2 / 4 = 0.5 and 3 x 1 / 4 = 0.75
        for (
        (share, balance) in
        listOf(Share.ThreeQuarters to 1L, Share.Half to 1L, Share.Quarter to 3L)
        ) {
            val buy = typed("5")
            val sell = openTicket(Side.Sell)
            assertEquals(buy, buy.choose(share, balances(usd = balance, btc = 100)))
            assertEquals(sell, sell.choose(share, balances(usd = 100, btc = balance)))
        }
    }

    @Test
    fun `F-16 a unit switch that is too large for the sum changes nothing`() {
        // 64 bits hold 92,233,720,368 x 100,000,000 and 1,805,846,893,317 x 5,107,505.
        val inUsd = typed("922337203.69")
        val inBtc = typed("18058.46893318", AmountUnit.Btc)

        assertEquals(inUsd, inUsd.switchUnit(AmountUnit.Btc, price, unitedStates))
        assertEquals(inBtc, inBtc.switchUnit(AmountUnit.Usd, price, unitedStates))
    }

    @Test
    fun `F-98 a paste of nothing or only spaces changes nothing`() {
        val max = openTicket(Side.Buy).choose(Share.Max, balances(usd = 50_000))
        for (before in listOf(openTicket(Side.Buy), typed("500"), typed("5.001"), max)) {
            for (text in listOf("", "   ", "\n")) {
                assertEquals(before, before.paste(text, unitedStates))
            }
        }
    }

    @Test
    fun `F-98 a refused paste keeps its text and stays refused after a unit switch`() {
        for (text in listOf("abc", "5 or 6", "1.000,50", " -5 ", "1,00")) {
            val refused = openTicket(Side.Buy).paste(text, unitedStates)

            assertEquals(Entry.Typed(text, null), refused.entry)
            assertEquals(
                Ticket(Side.Buy, AmountUnit.Btc, Entry.Typed(text, null)),
                refused.switchUnit(AmountUnit.Btc, price, unitedStates),
            )
        }
    }

    // "Reading an amount" refuses these two only because of the unit that is shown.
    @Test
    fun `F-98 a refused paste is read as pasted text in the new unit`() {
        val inUsd = openTicket(Side.Buy).paste("0.5 BTC", unitedStates)
        val inBtc = emptyTicket(AmountUnit.Btc).paste("$1,500", unitedStates)

        assertEquals(
            Entry.Typed("0.5", btc(50_000_000)),
            inUsd.switchUnit(AmountUnit.Btc, price, unitedStates).entry,
        )
        assertEquals(
            Entry.Typed("1500", usd(150_000)),
            inBtc.switchUnit(AmountUnit.Usd, price, unitedStates).entry,
        )
    }

    @Test
    fun `F-48 the unit that is already shown changes nothing`() {
        for (before in listOf(typed("500"), typed("5.001"), openTicket(Side.Buy))) {
            assertEquals(before, before.switchUnit(AmountUnit.Usd, price, unitedStates))
        }
    }

    @Test
    fun `F-47 a tap on the side that is already open changes nothing`() {
        for (side in Side.entries) {
            val half = openTicket(side).choose(Share.Half, balances(usd = 10, btc = 10))
            for (before in listOf(typed("500", side = side), typed("5.001", side = side), half)) {
                assertEquals(before, before.switchSide(side))
            }
        }
    }

    @Test
    fun `F-97 a region change swaps only the decimal point of text that is no amount`() {
        val changed =
            mapOf(
                typed("5.001") to "5,001",
                typed("1.2.3") to "1,2,3",
                openTicket(Side.Buy).paste("abc 1.5", unitedStates) to "abc 1,5",
            )
        for ((before, text) in changed) {
            assertEquals(
                Entry.Typed(text, null),
                before.changeRegion(unitedStates, germany).entry,
            )
        }
    }
}
