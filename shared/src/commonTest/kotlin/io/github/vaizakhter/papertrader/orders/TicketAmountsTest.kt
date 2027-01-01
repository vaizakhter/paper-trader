package io.github.vaizakhter.papertrader.orders

import io.github.vaizakhter.papertrader.money.AmountUnit
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Side
import io.github.vaizakhter.papertrader.money.allRegions
import io.github.vaizakhter.papertrader.money.germany
import io.github.vaizakhter.papertrader.money.unitedStates
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// The price of the examples in F-48: $51,075.05.
private val price = Price(5_107_505)

/** Units, percentages and the event for SM-5. Expected amounts by hand from F-10 and F-48. */
class TicketAmountsTest {
    @Test
    fun `F-48 USD becomes BTC rounded down with 8 decimals`() {
        // 50,000 x 100,000,000 / 5,107,505 = 978,951.28
        assertEquals(
            Ticket(Side.Buy, AmountUnit.Btc, Entry.Typed("0.00978951", btc(978_951))),
            typed("500").switchUnit(AmountUnit.Btc, price, unitedStates),
        )
        // 1 cent: 100,000,000 / 5,107,505 = 19.58
        assertEquals(
            Entry.Typed("0.00000019", btc(19)),
            typed("0.01").switchUnit(AmountUnit.Btc, price, unitedStates).entry,
        )
    }

    @Test
    fun `F-48 BTC becomes USD rounded down with 2 decimals`() {
        // 978,951 x 5,107,505 / 100,000,000 = 49,999.97
        assertEquals(
            Ticket(Side.Sell, AmountUnit.Usd, Entry.Typed("499.99", usd(49_999))),
            typed("0.00978951", AmountUnit.Btc, Side.Sell)
                .switchUnit(AmountUnit.Usd, price, unitedStates),
        )
    }

    @Test
    fun `F-48 a side does not change the rounding`() {
        for (side in Side.entries) {
            assertEquals(
                btc(978_951),
                typed("500", side = side)
                    .switchUnit(AmountUnit.Btc, price, unitedStates)
                    .amount(),
            )
            assertEquals(
                usd(49_999),
                typed("0.00978951", AmountUnit.Btc, side)
                    .switchUnit(AmountUnit.Usd, price, unitedStates)
                    .amount(),
            )
        }
    }

    @Test
    fun `F-48 whole amounts keep all their decimals`() {
        // 0.01 BTC at $50,000.00 is $500.00.
        val round = Price(5_000_000)

        assertEquals(
            Entry.Typed("500.00", usd(50_000)),
            typed("0.01", AmountUnit.Btc).switchUnit(AmountUnit.Usd, round, unitedStates).entry,
        )
        assertEquals(
            Entry.Typed("0.01000000", btc(1_000_000)),
            typed("500").switchUnit(AmountUnit.Btc, round, unitedStates).entry,
        )
    }

    @Test
    fun `F-48 an amount worth less than 1 cent becomes 0`() {
        // 1 satoshi x 5,107,505 / 100,000,000 = 0.05 cents
        assertEquals(
            Entry.Typed("0.00", usd(0)),
            typed("0.00000001", AmountUnit.Btc)
                .switchUnit(AmountUnit.Usd, price, unitedStates)
                .entry,
        )
        assertEquals(
            Entry.Typed("0.00000000", btc(0)),
            typed("0").switchUnit(AmountUnit.Btc, price, unitedStates).entry,
        )
    }

    @Test
    fun `F-48 the new text has the decimal point of the region and no separators`() {
        // 1 BTC is $51,075.05.
        for (region in allRegions) {
            assertEquals(
                Entry.Typed("51075${region.decimalPoint}05", usd(5_107_505)),
                typed("1", AmountUnit.Btc, region = region)
                    .switchUnit(AmountUnit.Usd, price, region)
                    .entry,
            )
        }
    }

    @Test
    fun `F-96 digits of another alphabet become 0 to 9 in the new unit`() {
        assertEquals(
            Entry.Typed("0.00978951", btc(978_951)),
            typed("\u0665\u0660\u0660").switchUnit(AmountUnit.Btc, price, unitedStates).entry,
        )
    }

    @Test
    fun `F-48 there and back is never more than at the start`() {
        for (cents in listOf(0L, 1, 2, 499, 500, 501, 50_000, 1_000_973, 1_000_000_000)) {
            for (at in listOf(1_000_000L, 5_107_505, 9_999_999, 100_000_000)) {
                val start = typed("${cents / 100}.${(cents % 100).toString().padStart(2, '0')}")
                val there = start.switchUnit(AmountUnit.Btc, Price(at), unitedStates)
                val back = there.switchUnit(AmountUnit.Usd, Price(at), unitedStates)

                // At these prices the lost part of 1 satoshi is worth 1 cent at most.
                assertEquals(usd(cents), start.amount())
                assertTrue(
                    back.amount() in listOf(usd(cents), usd(maxOf(cents - 1, 0))),
                    "$cents at $at",
                )
            }
        }
    }

    @Test
    fun `F-48 an empty amount stays empty`() {
        assertEquals(
            emptyTicket(AmountUnit.Btc),
            openTicket(Side.Buy).switchUnit(AmountUnit.Btc, price, unitedStates),
        )
        assertEquals(
            emptyTicket(AmountUnit.Usd),
            emptyTicket(AmountUnit.Btc).switchUnit(AmountUnit.Usd, price, unitedStates),
        )
    }

    @Test
    fun `F-48 text that is no amount stays and is read again in the new unit`() {
        val asBtc = typed("0.123").switchUnit(AmountUnit.Btc, price, unitedStates)
        val asUsd =
            typed("0,123456789", AmountUnit.Btc, region = germany)
                .switchUnit(AmountUnit.Usd, price, germany)

        assertEquals(
            Ticket(Side.Buy, AmountUnit.Btc, Entry.Typed("0.123", btc(12_300_000))),
            asBtc,
        )
        assertEquals(
            Ticket(Side.Buy, AmountUnit.Usd, Entry.Typed("0,123456789", null)),
            asUsd,
        )
    }

    @Test
    fun `F-48 the unit that is already shown keeps the amount`() {
        val ticket = typed("500").switchUnit(AmountUnit.Usd, price, unitedStates)

        assertEquals(AmountUnit.Usd, ticket.unit)
        assertEquals(usd(50_000), ticket.amount())
    }

    @Test
    fun `F-48 a percentage stays the same share of the balance`() {
        for (amount in listOf(usd(1_000_973), btc(978_951))) {
            for (share in Share.entries) {
                val inUsd = Ticket(Side.Sell, AmountUnit.Usd, Entry.Part(share, amount))
                val inBtc = Ticket(Side.Sell, AmountUnit.Btc, Entry.Part(share, amount))

                assertEquals(inBtc, inUsd.switchUnit(AmountUnit.Btc, price, unitedStates))
                assertEquals(inUsd, inBtc.switchUnit(AmountUnit.Usd, price, unitedStates))
            }
        }
    }

    // 64 bits hold 92,233,720,368 x 100,000,000 and 1,805,846,893,317 x 5,107,505.

    @Test
    fun `F-16 the largest amounts that fit in the sum are converted`() {
        assertEquals(
            Entry.Typed("18058.46893307", btc(1_805_846_893_307)),
            typed("922337203.68").switchUnit(AmountUnit.Btc, price, unitedStates).entry,
        )
        assertEquals(
            Entry.Typed("922337203.68", usd(92_233_720_368)),
            typed("18058.46893317", AmountUnit.Btc)
                .switchUnit(AmountUnit.Usd, price, unitedStates)
                .entry,
        )
    }

    // The spec does not say what shows after such a tap. A wrong amount is never right (F-16).
    @Test
    fun `F-16 an amount too large for the sum never becomes a wrong one`() {
        val cents = usd(92_233_720_369)
        val satoshis = btc(1_805_846_893_318)

        val inBtc = typed("922337203.69").switchUnit(AmountUnit.Btc, price, unitedStates)
        val inUsd =
            typed("18058.46893318", AmountUnit.Btc)
                .switchUnit(AmountUnit.Usd, price, unitedStates)
        val most = typed("92233720368547758.07").switchUnit(AmountUnit.Btc, price, unitedStates)

        assertTrue(inBtc.amount() in listOf(null, cents, btc(1_805_846_893_326)), "$inBtc")
        assertTrue(inUsd.amount() in listOf(null, satoshis, usd(92_233_720_368)), "$inUsd")
        assertTrue(most.amount() in listOf(null, usd(Long.MAX_VALUE)), "$most")
    }

    @Test
    fun `F-10 the example sells half of the BTC rounded down`() {
        val ticket = openTicket(Side.Sell).choose(Share.Half, balances(btc = 978_951))

        // The unit that is shown stays USD, and the exact side is the BTC (F-49).
        assertEquals(
            Ticket(Side.Sell, AmountUnit.Usd, Entry.Part(Share.Half, btc(489_475))),
            ticket,
        )
    }

    @Test
    fun `F-10 each share of the balance that is spent is rounded down`() {
        // 978,951: a quarter is 244,737.75 and three quarters are 734,213.25.
        val expected =
            mapOf(
                1L to listOf(null, null, null, 1L),
                3L to listOf(null, 1L, 2L, 3L),
                4L to listOf(1L, 2L, 3L, 4L),
                978_951L to listOf(244_737L, 489_475L, 734_213L, 978_951L),
                Long.MAX_VALUE to
                    listOf(
                        2_305_843_009_213_693_951L,
                        4_611_686_018_427_387_903L,
                        6_917_529_027_641_081_855L,
                        Long.MAX_VALUE,
                    ),
            )
        for ((balance, parts) in expected) {
            for ((share, part) in Share.entries.zip(parts)) {
                if (part == null) continue
                assertEquals(
                    Entry.Part(share, usd(part)),
                    openTicket(Side.Buy).choose(share, balances(usd = balance, btc = 9)).entry,
                )
                assertEquals(
                    Entry.Part(share, btc(part)),
                    openTicket(Side.Sell).choose(share, balances(usd = 9, btc = balance)).entry,
                )
            }
        }
    }

    @Test
    fun `F-10 a balance of 0 changes nothing`() {
        for (share in Share.entries) {
            for (before in listOf(openTicket(Side.Buy), typed("5"), typed("5.001"))) {
                assertEquals(before, before.choose(share, balances(usd = 0, btc = 100)))
            }
            val sell = typed("0.5", AmountUnit.Btc, Side.Sell)
            assertEquals(sell, sell.choose(share, balances(usd = 100, btc = 0)))
        }
    }

    @Test
    fun `F-10 a percentage replaces what was typed and the earlier percentage`() {
        val own = balances(usd = 1_000)
        val max = typed("7").choose(Share.Max, own)

        assertEquals(Entry.Part(Share.Max, usd(1_000)), max.entry)
        assertEquals(Entry.Part(Share.Half, usd(500)), max.choose(Share.Half, own).entry)
    }

    @Test
    fun `F-10 typing and pasting cancel the percentage`() {
        val max = emptyTicket(AmountUnit.Btc, Side.Sell).choose(Share.Max, balances(btc = 7))

        assertEquals(
            Entry.Typed("0.5", btc(50_000_000)),
            max.type("0.5", unitedStates).entry,
        )
        assertEquals(
            Entry.Typed("0.5", btc(50_000_000)),
            max.paste("0.5", unitedStates).entry,
        )
        assertEquals(Entry.Nothing, max.type("", unitedStates).entry)
    }

    @Test
    fun `SM-5 an empty amount sends InputCleared with and without a market`() {
        for (market in listOf(null, fits)) {
            assertEquals(TicketEvent.InputCleared, openTicket(Side.Sell).event(market))
        }
    }

    @Test
    fun `SM-5 text that is no amount sends InputInvalid without a reason`() {
        for (market in listOf(null, fits)) {
            assertEquals(TicketEvent.InputInvalid(null, null), typed("5.001").event(market))
        }
    }

    @Test
    fun `SM-5 an amount sends InputValid with the market it was given`() {
        for (market in listOf(null, fits)) {
            for (side in Side.entries) {
                assertInput(OrderInput(side, usd(50_000), false), typed("500", side = side), market)
                assertInput(
                    OrderInput(side, btc(50_000_000), false),
                    typed("0.5", AmountUnit.Btc, side),
                    market,
                )
            }
        }
    }

    // SM-5 checks the minimum and the balance, so the ticket sends these too.
    @Test
    fun `SM-5 amounts of 0 and under the minimum and over the balance are sent`() {
        val poor = market(price = 5_107_505, usd = 10_000)
        for ((text, cents) in listOf("0" to 0L, "4.99" to 499L, "200" to 20_000L)) {
            assertInput(OrderInput(Side.Buy, usd(cents), false), typed(text), poor)
        }
    }

    @Test
    fun `F-10 only Max of a sell is the whole balance`() {
        val own = balances(usd = 1_000, btc = 1_000)
        val parts = listOf(250L, 500L, 750L, 1_000L)
        for ((share, part) in Share.entries.zip(parts)) {
            for (unit in AmountUnit.entries) {
                assertInput(
                    OrderInput(Side.Sell, btc(part), wholeBalance = share == Share.Max),
                    emptyTicket(unit, Side.Sell).choose(share, own),
                    fits,
                )
                assertInput(
                    OrderInput(Side.Buy, usd(part), wholeBalance = false),
                    emptyTicket(unit, Side.Buy).choose(share, own),
                    fits,
                )
            }
        }
    }

    @Test
    fun `F-10 a typed amount equal to the balance is not the whole balance`() {
        val max = emptyTicket(AmountUnit.Btc, Side.Sell).choose(Share.Max, balances(btc = 978_951))
        val expected = OrderInput(Side.Sell, btc(978_951), wholeBalance = false)

        assertInput(expected, max.type("0.00978951", unitedStates), fits)
        assertInput(expected, max.paste("0.00978951 BTC", unitedStates), fits)
    }

    private fun assertInput(
        expected: OrderInput,
        ticket: Ticket,
        market: Market?,
    ) {
        assertEquals(TicketEvent.InputValid(expected, market), ticket.event(market))
    }
}
