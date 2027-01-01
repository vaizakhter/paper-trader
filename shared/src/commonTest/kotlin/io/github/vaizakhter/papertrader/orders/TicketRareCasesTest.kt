package io.github.vaizakhter.papertrader.orders

import io.github.vaizakhter.papertrader.money.AmountUnit
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Side
import io.github.vaizakhter.papertrader.money.germany
import io.github.vaizakhter.papertrader.money.readPasted
import io.github.vaizakhter.papertrader.money.unitedStates
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private val price = Price(5_107_505)

private const val PASTES = 5_000
private const val PASTED_CHARACTERS = "0123456789.,$ -a"
private const val KEPT_CHARACTERS = "0123456789."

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

    @Test
    fun `F-98 an edit of a refused paste never drops a character to get an amount`() {
        val edits =
            listOf("1,50" to "1,5", "-5" to "-50", "5 or 6" to "5 or 67", "1.000,50" to "1.000,5")
        for ((text, edited) in edits) {
            for (unit in AmountUnit.entries) {
                assertEquals(
                    Entry.Typed(edited, null),
                    emptyTicket(unit).paste(text, unitedStates).type(edited, unitedStates).entry,
                )
            }
        }
    }

    @Test
    fun `F-98 an edit can make one clear amount of a refused paste`() {
        val pasted = openTicket(Side.Buy).paste("1,50", unitedStates)

        assertEquals(
            Entry.Typed("5", usd(500)),
            openTicket(Side.Buy).paste("5 or 6", unitedStates).type("5", unitedStates).entry,
        )
        assertEquals(Entry.Typed("1.50", usd(150)), pasted.type("1.50", unitedStates).entry)
        assertEquals(Entry.Nothing, pasted.type("", unitedStates).entry)
    }

    @Test
    fun `F-98 a refused paste edited until only spaces are left is nothing`() {
        val refused = openTicket(Side.Buy).paste(" a ", unitedStates)

        assertEquals(Entry.Nothing, refused.type("  ", unitedStates).entry)
    }

    @Test
    fun `F-50 typing after a corrected paste ignores characters again`() {
        val corrected =
            openTicket(Side.Buy).paste("1,50", unitedStates).type("1.50", unitedStates)
        val tooLong =
            openTicket(Side.Buy).paste("1,505", germany).type("1,505", germany)

        assertEquals(Entry.Typed("1.5", usd(150)), corrected.type("1.5a", unitedStates).entry)
        assertEquals(Entry.Typed("1,50", usd(150)), tooLong.type("1,50a", germany).entry)
    }

    @Test
    fun `F-50 typed text that is no amount can be corrected`() {
        assertEquals(
            Entry.Typed("1.2", usd(120)),
            typed("1.2.3").type("1.2", unitedStates).entry,
        )
        assertEquals(Entry.Typed(".5", usd(50)), typed(".").type(".5", unitedStates).entry)
        assertEquals(
            Entry.Typed("1.23", usd(123)),
            typed("1.234").type("1.23a", unitedStates).entry,
        )
    }

    @Test
    fun `F-98 random deletions in a refused paste give only what a paste would give`() {
        // To repeat a failed run, put its printed seed here.
        val seed = Random.nextLong()
        val random = Random(seed)
        var amounts = 0
        var refusals = 0
        repeat(PASTES) {
            val unit = AmountUnit.entries.random(random)
            var text =
                (0..random.nextInt(8)).map { PASTED_CHARACTERS.random(random) }.joinToString("")
            var ticket = emptyTicket(unit).paste(text, unitedStates)
            while (text.any { it !in KEPT_CHARACTERS } && ticket.entry == Entry.Typed(text, null)) {
                val before = text
                text = text.removeRange(random.nextInt(text.length).let { it..it })
                ticket = ticket.type(text, unitedStates)

                val message = "Seed $seed: '$before' to '$text' in $unit"
                assertEquals(readPasted(text, unit, unitedStates), ticket.amount(), message)
                if (ticket.amount() == null) refusals++ else amounts++
            }
        }
        assertTrue(amounts > 0 && refusals > 0, "Seed $seed: $amounts amounts, $refusals refusals")
    }
}
