package io.github.vaizakhter.papertrader.money

import kotlin.test.Test
import kotlin.test.assertEquals

/** Expected amounts: "Reading an amount" refuses everything that its table does not name. */
class ReadAmountStrictTest {
    @Test
    fun `F-98 BTC written in another way than the table is refused`() {
        for (text in listOf("0.5BTC", "BTC 0.5", "0.5 btc", "0.5  BTC", "0.5\u00A0BTC")) {
            assertEquals(null, readPasted(text, AmountUnit.Btc, unitedStates), text)
        }
    }

    @Test
    fun `F-20 typed BTC and spaces are refused`() {
        for (text in listOf("0.5 BTC", " 0.5", "0.5 ")) {
            assertEquals(null, readTyped(text, AmountUnit.Btc, unitedStates), text)
        }
    }

    @Test
    fun `F-98 zeros in front of a number with thousands separators are refused`() {
        for (text in listOf("0,007", "0,000", "01,000", "001,000", "\u0660,\u0660\u0660\u0667")) {
            assertEquals(null, readPasted(text, AmountUnit.Usd, unitedStates), text)
        }
    }

    @Test
    fun `F-20 digits of two alphabets in one amount are refused`() {
        for (read in listOf(::readTyped, ::readPasted)) {
            for (text in listOf("1\u0662", "\u0661.5", "\u0661\u06F2", "0\u0665")) {
                assertEquals(null, read(text, AmountUnit.Usd, unitedStates), text)
            }
        }
    }

    @Test
    fun `F-98 no-break spaces tabs and line breaks around the text are allowed`() {
        val expected = Amount.Usd(Cents(50_000))

        for (space in listOf("\u00A0", "\u202F", "\t", "\n", "\r\n")) {
            assertEquals(expected, readPasted("$space$500$space", AmountUnit.Usd, unitedStates))
        }
    }

    @Test
    fun `F-98 a space that is also the thousands separator is allowed around the text`() {
        val expected = Amount.Usd(Cents(100_050))

        assertEquals(expected, readPasted("\u202F$1\u202F000,50\u202F", AmountUnit.Usd, france))
        assertEquals(null, readPasted("$\u202F500", AmountUnit.Usd, france))
    }
}
