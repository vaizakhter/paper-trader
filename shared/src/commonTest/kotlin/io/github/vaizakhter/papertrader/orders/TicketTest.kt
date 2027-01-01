package io.github.vaizakhter.papertrader.orders

import io.github.vaizakhter.papertrader.money.Amount
import io.github.vaizakhter.papertrader.money.AmountUnit
import io.github.vaizakhter.papertrader.money.Cents
import io.github.vaizakhter.papertrader.money.Region
import io.github.vaizakhter.papertrader.money.Side
import io.github.vaizakhter.papertrader.money.allRegions
import io.github.vaizakhter.papertrader.money.arabic
import io.github.vaizakhter.papertrader.money.france
import io.github.vaizakhter.papertrader.money.germany
import io.github.vaizakhter.papertrader.money.india
import io.github.vaizakhter.papertrader.money.readTyped
import io.github.vaizakhter.papertrader.money.switzerland
import io.github.vaizakhter.papertrader.money.unitedStates
import io.github.vaizakhter.papertrader.money.usdText
import kotlin.test.Test
import kotlin.test.assertEquals

/** What is typed and pasted. Expected amounts: "Reading an amount", and by hand from F-20. */
class TicketTest {
    @Test
    fun `F-47 the ticket opens on its side with no amount and in USD`() {
        for (side in Side.entries) {
            assertEquals(Ticket(side, AmountUnit.Usd, Entry.Nothing), openTicket(side))
        }
    }

    @Test
    fun `F-47 switching side clears a typed amount and keeps the unit`() {
        for (unit in AmountUnit.entries) {
            assertEquals(
                emptyTicket(unit, Side.Sell),
                typed("500", unit, Side.Buy).switchSide(Side.Sell),
            )
            assertEquals(
                emptyTicket(unit, Side.Buy),
                typed("500", unit, Side.Sell).switchSide(Side.Buy),
            )
        }
    }

    @Test
    fun `F-47 switching side clears a percentage and text that is no amount`() {
        val max = emptyTicket(AmountUnit.Btc).choose(Share.Max, balances(usd = 50_000, btc = 7))

        assertEquals(emptyTicket(AmountUnit.Btc, Side.Sell), max.switchSide(Side.Sell))
        assertEquals(
            emptyTicket(AmountUnit.Usd, Side.Sell),
            typed("500.001").switchSide(Side.Sell),
        )
    }

    @Test
    fun `F-50 a typed amount is kept as it was typed`() {
        for (text in listOf("5", "500", "500.1", "500.10", "0.", "5.", ".5", "007")) {
            assertEquals(text, typed(text).text())
        }
        assertEquals(usd(50_010), typed("500.1").amount())
        assertEquals(usd(500), typed("5.").amount())
        assertEquals(usd(50), typed(".5").amount())
        assertEquals(usd(700), typed("007").amount())
        assertEquals(btc(978_951), typed("0.00978951", AmountUnit.Btc).amount())
    }

    @Test
    fun `F-50 typing keeps the side and the unit`() {
        assertEquals(
            Ticket(Side.Sell, AmountUnit.Btc, Entry.Typed("0.5", btc(50_000_000))),
            typed("0.5", AmountUnit.Btc, Side.Sell),
        )
    }

    @Test
    fun `F-50 a character that no amount can have is ignored`() {
        val texts =
            listOf("5a", "a5", "-5", "+5", "$5", "5 ", " 5", "5%", "5\n", "5\u00B2", "5\u20AC") +
                listOf("5\uD83D\uDE00", "5 BTC", "5_", "5/")
        for (text in texts) {
            assertEquals(Entry.Typed("5", usd(500)), typed(text).entry, text)
        }
    }

    @Test
    fun `F-50 a letter between two digits is ignored`() {
        assertEquals(Entry.Typed("12.5", usd(1_250)), typed("1x2.y5").entry)
    }

    @Test
    fun `F-50 only ignored characters leave the amount empty`() {
        for (text in listOf("a", "abc", "$", "-", " ", ",")) {
            assertEquals(emptyTicket(AmountUnit.Usd), typed(text), text)
        }
    }

    @Test
    fun `F-50 a typed thousands separator is ignored in every region`() {
        for (region in allRegions) {
            assertEquals(
                Entry.Typed("1234567${region.decimalPoint}89", usd(123_456_789)),
                typed("1${region.thousands}234567${region.decimalPoint}89", region = region).entry,
            )
        }
    }

    @Test
    fun `F-20 the decimal point of every region is read`() {
        for (region in allRegions) {
            val text = "0${region.decimalPoint}5"
            assertEquals(
                Entry.Typed(text, btc(50_000_000)),
                typed(text, AmountUnit.Btc, region = region).entry,
            )
            assertEquals(Entry.Typed(text, usd(50)), typed(text, region = region).entry)
        }
    }

    @Test
    fun `F-20 digits of another alphabet are read and not ignored`() {
        // 12.5 in Arabic, Persian, Hindi and full-width digits.
        val texts =
            listOf(
                "\u0661\u0662.\u0665",
                "\u06F1\u06F2.\u06F5",
                "\u0967\u0968.\u096B",
                "\uFF11\uFF12.\uFF15",
            )
        for (text in texts) {
            assertEquals(usd(1_250), typed(text).amount(), text)
            assertEquals(btc(1_250_000_000), typed(text, AmountUnit.Btc).amount(), text)
        }
        assertEquals(usd(1_250), typed("\u0661\u0662\u066B\u0665", region = arabic).amount())
    }

    @Test
    fun `F-20 digits of two alphabets are no amount`() {
        assertRefused(typed("1\u0662"))
        assertRefused(typed("\u0661.5"))
    }

    @Test
    fun `F-20 too many decimals are no amount and are not cut off`() {
        assertEquals(usd(50_001), typed("500.01").amount())
        assertEquals("500.001", typed("500.001").text())
        assertRefused(typed("500.001"))
        assertRefused(typed("500.010"))
        assertEquals(btc(1), typed("0.00000001", AmountUnit.Btc).amount())
        assertEquals("0.000000001", typed("0.000000001", AmountUnit.Btc).text())
        assertRefused(typed("0.000000001", AmountUnit.Btc))
    }

    @Test
    fun `F-20 only a decimal point stays in the field and is no amount`() {
        for (region in allRegions) {
            val ticket = typed(region.decimalPoint.toString(), region = region)
            assertEquals(region.decimalPoint.toString(), ticket.text())
            assertRefused(ticket)
        }
    }

    // The largest 64-bit number (F-13) is 9,223,372,036,854,775,807.

    @Test
    fun `F-20 very long text is no amount and never a smaller one`() {
        assertEquals(usd(Long.MAX_VALUE), typed("92233720368547758.07").amount())
        assertRefused(typed("92233720368547758.08"))
        assertRefused(typed("92233720368.54775808", AmountUnit.Btc))
        assertRefused(typed("184467440737095516.17"))
        assertRefused(typed("9".repeat(10_000)))
        assertEquals(usd(700), typed("0".repeat(10_000) + "7").amount())
    }

    @Test
    fun `F-52 deleting the text makes the amount empty`() {
        for (before in listOf(typed("5"), typed("500.001"), typed("."))) {
            assertEquals(emptyTicket(AmountUnit.Usd), before.type("", unitedStates))
        }
    }

    @Test
    fun `F-98 pasted text shows only digits and the decimal point`() {
        val pasted =
            mapOf(
                "500" to Entry.Typed("500", usd(50_000)),
                "$500" to Entry.Typed("500", usd(50_000)),
                " 500.00 " to Entry.Typed("500.00", usd(50_000)),
                "  $1,234.56\n" to Entry.Typed("1234.56", usd(123_456)),
            )
        for ((text, expected) in pasted) {
            assertEquals(expected, openTicket(Side.Buy).paste(text, unitedStates).entry, text)
        }
        assertEquals(
            Ticket(Side.Sell, AmountUnit.Btc, Entry.Typed("0.5", btc(50_000_000))),
            emptyTicket(AmountUnit.Btc, Side.Sell).paste(" 0.5 BTC ", unitedStates),
        )
    }

    @Test
    fun `F-98 an amount of the app is pasted in every region`() {
        for (region in allRegions) {
            val text = usdText(Cents(123_456_789), region)
            assertEquals(
                Entry.Typed("1234567${region.decimalPoint}89", usd(123_456_789)),
                openTicket(Side.Buy).paste(text, region).entry,
                text,
            )
        }
    }

    @Test
    fun `F-98 pasted text that is not one clear amount is refused`() {
        val texts =
            listOf("abc", "1.000,50", "-5", "5a", "5 or 6", "1,00", "1.2.3", "$ 500", "500$") +
                listOf("500.001", "0.5 BTC", "1e5", "+5", ".", "9".repeat(10_000))
        for (text in texts) {
            assertRefused(openTicket(Side.Buy).paste(text, unitedStates), text)
        }
        assertRefused(emptyTicket(AmountUnit.Btc).paste("$0.5", unitedStates))
        assertRefused(openTicket(Side.Buy).paste("1,000.50", germany))
        assertRefused(openTicket(Side.Buy).paste("1,234,567.89", india))
    }

    @Test
    fun `F-98 refused text leaves no earlier amount behind`() {
        val max = openTicket(Side.Buy).choose(Share.Max, balances(usd = 50_000))

        assertRefused(typed("500").paste("abc", unitedStates))
        assertRefused(max.paste("1.000,50", unitedStates))
    }

    @Test
    fun `F-98 pasted text takes the place of the earlier amount`() {
        assertEquals(
            Entry.Typed("20", usd(2_000)),
            typed("500").paste("$20", unitedStates).entry,
        )
    }

    @Test
    fun `F-97 the example keeps 50000000 satoshis when the region changes`() {
        assertSameAmount(typed("0.5", AmountUnit.Btc), unitedStates, germany, btc(50_000_000))
        assertSameAmount(
            typed("0,5", AmountUnit.Btc, region = germany),
            germany,
            unitedStates,
            btc(50_000_000),
        )
    }

    @Test
    fun `F-97 every change of region keeps the amount and its two decimals`() {
        for (from in allRegions) {
            for (to in allRegions) {
                val before = typed("1234${from.decimalPoint}56", region = from)
                assertSameAmount(before, from, to, usd(123_456))
                assertEquals(
                    "1234${to.decimalPoint}56",
                    before.changeRegion(from, to).text(),
                )
            }
        }
    }

    @Test
    fun `F-97 a change of region never makes an amount of text that is none`() {
        // 1.234 would be one thousand in Germany, if its point were taken for a separator.
        assertRefused(typed("1.234").changeRegion(unitedStates, germany))
        assertRefused(typed("1,234", region = germany).changeRegion(germany, unitedStates))
        assertRefused(typed("9".repeat(40)).changeRegion(unitedStates, france))
        assertRefused(typed(".").changeRegion(unitedStates, germany))
    }

    @Test
    fun `F-97 a change of region keeps an empty amount and a percentage`() {
        val empty = emptyTicket(AmountUnit.Btc, Side.Sell)
        val half = empty.choose(Share.Half, balances(btc = 978_951))

        assertEquals(empty, empty.changeRegion(unitedStates, germany))
        assertEquals(half, half.changeRegion(switzerland, arabic))
    }

    private fun assertSameAmount(
        before: Ticket,
        from: Region,
        to: Region,
        expected: Amount,
    ) {
        val after = before.changeRegion(from, to)
        assertEquals(expected, after.amount())
        assertEquals(expected, readTyped(after.text().orEmpty(), after.unit, to))
        assertEquals(before.copy(entry = after.entry), after)
    }
}
