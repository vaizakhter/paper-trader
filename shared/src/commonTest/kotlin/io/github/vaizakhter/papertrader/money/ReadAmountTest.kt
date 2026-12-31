package io.github.vaizakhter.papertrader.money

import kotlin.test.Test
import kotlin.test.assertEquals

/** Expected amounts: "Reading an amount" in "Region examples", and by hand from F-20 to F-98. */
class ReadAmountTest {
    @Test
    fun `F-20 a German phone reads a typed comma as the decimal point`() {
        assertEquals(btc(50_000_000), readTyped("0,5", AmountUnit.Btc, germany))
        assertEquals(usd(50), readTyped("0,5", AmountUnit.Usd, germany))
    }

    @Test
    fun `F-20 a US phone reads a typed point as the decimal point`() {
        assertEquals(btc(50_000_000), readTyped("0.5", AmountUnit.Btc, unitedStates))
        assertEquals(usd(50), readTyped("0.5", AmountUnit.Usd, unitedStates))
    }

    @Test
    fun `F-20 the decimal point of another region is refused`() {
        assertEquals(null, readTyped("0,5", AmountUnit.Usd, unitedStates))
        assertEquals(null, readTyped("0,5", AmountUnit.Btc, unitedStates))
        assertEquals(null, readTyped("0.5", AmountUnit.Usd, germany))
        assertEquals(null, readTyped("0.5", AmountUnit.Btc, germany))
    }

    @Test
    fun `F-20 USD has up to 2 decimals`() {
        assertEquals(usd(50_000), readTyped("500", AmountUnit.Usd, unitedStates))
        assertEquals(usd(50_010), readTyped("500.1", AmountUnit.Usd, unitedStates))
        assertEquals(usd(50_001), readTyped("500.01", AmountUnit.Usd, unitedStates))
        assertEquals(null, readTyped("500.001", AmountUnit.Usd, unitedStates))
        assertEquals(null, readTyped("500.010", AmountUnit.Usd, unitedStates))
    }

    @Test
    fun `F-20 BTC has up to 8 decimals`() {
        assertEquals(btc(200_000_000), readTyped("2", AmountUnit.Btc, unitedStates))
        assertEquals(btc(978_951), readTyped("0.00978951", AmountUnit.Btc, unitedStates))
        assertEquals(btc(1), readTyped("0.00000001", AmountUnit.Btc, unitedStates))
        assertEquals(null, readTyped("0.000000001", AmountUnit.Btc, unitedStates))
        assertEquals(null, readTyped("0.500000000", AmountUnit.Btc, unitedStates))
    }

    @Test
    fun `F-20 typed 0 is an amount of 0`() {
        assertEquals(usd(0), readTyped("0", AmountUnit.Usd, unitedStates))
        assertEquals(btc(0), readTyped("0.00000000", AmountUnit.Btc, unitedStates))
    }

    // The largest 64-bit number (F-13) is 9,223,372,036,854,775,807.

    @Test
    fun `F-20 a typed amount too large to hold is refused`() {
        for (read in listOf(::readTyped, ::readPasted)) {
            assertEquals(
                usd(Long.MAX_VALUE),
                read("92233720368547758.07", AmountUnit.Usd, unitedStates),
            )
            assertEquals(null, read("92233720368547758.08", AmountUnit.Usd, unitedStates))
            assertEquals(
                btc(Long.MAX_VALUE),
                read("92233720368.54775807", AmountUnit.Btc, unitedStates),
            )
            assertEquals(null, read("92233720368.54775808", AmountUnit.Btc, unitedStates))
        }
    }

    @Test
    fun `F-20 a whole number too large to hold is refused`() {
        for (read in listOf(::readTyped, ::readPasted)) {
            assertEquals(null, read("92233720368547759", AmountUnit.Usd, unitedStates))
            assertEquals(null, read("92233720369", AmountUnit.Btc, unitedStates))
            assertEquals(null, read("9".repeat(40), AmountUnit.Usd, unitedStates))
        }
    }

    @Test
    fun `F-20 a number that would wrap around to a small amount is refused`() {
        // A 64-bit number starts again after 18,446,744,073,709,551,616, so these would be 1.
        for (read in listOf(::readTyped, ::readPasted)) {
            assertEquals(null, read("184467440737095516.17", AmountUnit.Usd, unitedStates))
            assertEquals(null, read("184467440737.09551617", AmountUnit.Btc, unitedStates))
        }
    }

    @Test
    fun `F-20 typed text that is not an amount is refused`() {
        assertAllRefused(
            ::readTyped,
            unitedStates,
            listOf("", " ", "abc", "5a", "a5", "5 5", ".", "..", "1.2.3", "1..2", "-5", "1e5"),
        )
        assertAllRefused(::readTyped, germany, listOf(",", "1,2,3", "1,,2", "-5"))
    }

    @Test
    fun `F-20 a typed dollar sign or thousands separator is refused`() {
        assertAllRefused(
            ::readTyped,
            unitedStates,
            listOf("$500", "$", "1,000", "1,000.50", "1,234,567"),
        )
        assertAllRefused(::readTyped, germany, listOf("1.000", "1.000,50"))
        assertAllRefused(::readTyped, india, listOf("1,00,000"))
    }

    @Test
    fun `F-20 a decimal point at the end or the start is read`() {
        for (read in listOf(::readTyped, ::readPasted)) {
            assertEquals(usd(0), read("0.", AmountUnit.Usd, unitedStates))
            assertEquals(usd(500), read("5.", AmountUnit.Usd, unitedStates))
            assertEquals(usd(50), read(".5", AmountUnit.Usd, unitedStates))
            assertEquals(btc(0), read("0,", AmountUnit.Btc, germany))
            assertEquals(btc(500_000_000), read("5,", AmountUnit.Btc, germany))
            assertEquals(btc(50_000_000), read(",5", AmountUnit.Btc, germany))
        }
    }

    @Test
    fun `F-20 zeros in front do not change the amount`() {
        for (read in listOf(::readTyped, ::readPasted)) {
            assertEquals(usd(700), read("007", AmountUnit.Usd, unitedStates))
            assertEquals(btc(700_000_000), read("007", AmountUnit.Btc, unitedStates))
            assertEquals(usd(50), read("00.5", AmountUnit.Usd, unitedStates))
            assertEquals(usd(700), read("0".repeat(40) + "7", AmountUnit.Usd, unitedStates))
        }
    }

    @Test
    fun `F-20 digits of another alphabet are read as 0 to 9`() {
        // 1234567890 in Arabic, Persian, Hindi and full-width digits.
        val texts =
            listOf(
                "\u0661\u0662\u0663\u0664\u0665\u0666\u0667\u0668\u0669\u0660",
                "\u06F1\u06F2\u06F3\u06F4\u06F5\u06F6\u06F7\u06F8\u06F9\u06F0",
                "\u0967\u0968\u0969\u096A\u096B\u096C\u096D\u096E\u096F\u0966",
                "\uFF11\uFF12\uFF13\uFF14\uFF15\uFF16\uFF17\uFF18\uFF19\uFF10",
            )
        for (read in listOf(::readTyped, ::readPasted)) {
            for (text in texts) {
                assertEquals(usd(123_456_789_000), read(text, AmountUnit.Usd, unitedStates))
                assertEquals(
                    btc(123_456_789_000_000_000),
                    read(text, AmountUnit.Btc, unitedStates),
                )
            }
        }
    }

    @Test
    fun `F-20 digits of another alphabet keep the separators of the region`() {
        // 0.5 and 1,234.50 in Arabic digits.
        val half = "\u0660\u066B\u0665"
        val grouped = "\u0661\u066C\u0662\u0663\u0664\u066B\u0665\u0660"

        assertEquals(btc(50_000_000), readTyped(half, AmountUnit.Btc, arabic))
        assertEquals(usd(123_450), readPasted(grouped, AmountUnit.Usd, arabic))
        assertEquals(null, readTyped(half, AmountUnit.Btc, unitedStates))
        assertEquals(null, readPasted(grouped, AmountUnit.Usd, unitedStates))
    }

    @Test
    fun `F-98 the example is refused on a US phone and read on a German phone`() {
        assertEquals(null, readPasted("1.000,50", AmountUnit.Usd, unitedStates))
        assertEquals(usd(100_050), readPasted("1.000,50", AmountUnit.Usd, germany))
    }

    @Test
    fun `F-98 the US way of writing is refused on a German phone`() {
        assertEquals(null, readPasted("1,000.50", AmountUnit.Usd, germany))
        assertEquals(usd(100_050), readPasted("1,000.50", AmountUnit.Usd, unitedStates))
    }

    @Test
    fun `F-98 one separator with 3 digits is read by the rules of the region`() {
        // 1.000 has 3 decimals on a US phone, and so has 1,000 on a German one (F-20).
        assertEquals(usd(100_000), readPasted("1,000", AmountUnit.Usd, unitedStates))
        assertEquals(null, readPasted("1.000", AmountUnit.Usd, unitedStates))
        assertEquals(usd(100_000), readPasted("1.000", AmountUnit.Usd, germany))
        assertEquals(null, readPasted("1,000", AmountUnit.Usd, germany))
    }

    @Test
    fun `F-98 a dollar sign and spaces around the text are allowed`() {
        assertEquals(usd(50_000), readPasted("$500", AmountUnit.Usd, unitedStates))
        assertEquals(usd(50_000), readPasted(" 500.00 ", AmountUnit.Usd, unitedStates))
        assertEquals(usd(123_456), readPasted("  $1,234.56  ", AmountUnit.Usd, unitedStates))
        assertEquals(usd(123_456), readPasted(" $1.234,56 ", AmountUnit.Usd, germany))
        assertEquals(btc(978_951), readPasted(" 0.00978951 ", AmountUnit.Btc, unitedStates))
    }

    @Test
    fun `F-98 a dollar sign is refused for an amount in BTC`() {
        for (text in listOf("$500", " $500 ", "$0.5", "$1,000.00")) {
            assertEquals(null, readPasted(text, AmountUnit.Btc, unitedStates), text)
        }
        assertEquals(null, readPasted("$0,5", AmountUnit.Btc, germany))
    }

    @Test
    fun `F-98 a dollar sign after the number or apart from it is refused`() {
        assertAllRefused(
            ::readPasted,
            unitedStates,
            listOf("$ 500", "500$", "500 $", " $ 500 ", "$500$"),
        )
    }

    @Test
    fun `F-98 BTC after the number is allowed for an amount in BTC`() {
        assertEquals(btc(50_000_000), readPasted("0.5 BTC", AmountUnit.Btc, unitedStates))
        assertEquals(btc(50_000_000), readPasted("  0.5 BTC  ", AmountUnit.Btc, unitedStates))
        assertEquals(btc(50_000_000), readPasted("0,5 BTC", AmountUnit.Btc, germany))
        assertEquals(
            btc(100_000_000_001),
            readPasted("1,000.00000001 BTC", AmountUnit.Btc, unitedStates),
        )
    }

    @Test
    fun `F-98 BTC after the number is refused for an amount in USD`() {
        assertEquals(null, readPasted("0.5 BTC", AmountUnit.Usd, unitedStates))
        assertEquals(null, readPasted("500 BTC", AmountUnit.Usd, unitedStates))
        assertEquals(null, readPasted("0,5 BTC", AmountUnit.Usd, germany))
    }

    @Test
    fun `F-98 BTC without one clear amount is refused`() {
        assertAllRefused(
            ::readPasted,
            unitedStates,
            listOf("BTC", " BTC", "$0.5 BTC", "0.5 BTC BTC", "-0.5 BTC", ". BTC", "0.5 ETH"),
        )
    }

    @Test
    fun `F-98 thousands separators are not required`() {
        assertEquals(usd(123_456_789), readPasted("1234567.89", AmountUnit.Usd, unitedStates))
        assertEquals(usd(123_456_789), readPasted("1234567,89", AmountUnit.Usd, germany))
        assertEquals(usd(123_456_789), readPasted("1234567.89", AmountUnit.Usd, india))
    }

    @Test
    fun `F-98 thousands separators in the right places are read`() {
        val oneCrore = usd(1_000_000_000)

        assertEquals(usd(9_999_900), readPasted("99,999", AmountUnit.Usd, unitedStates))
        assertEquals(usd(10_000_000), readPasted("100,000", AmountUnit.Usd, unitedStates))
        assertEquals(oneCrore, readPasted("10,000,000", AmountUnit.Usd, unitedStates))
        assertEquals(oneCrore, readPasted("10.000.000", AmountUnit.Usd, germany))
        assertEquals(usd(9_999_900), readPasted("99,999", AmountUnit.Usd, india))
        assertEquals(usd(10_000_000), readPasted("1,00,000", AmountUnit.Usd, india))
        assertEquals(oneCrore, readPasted("1,00,00,000", AmountUnit.Usd, india))
        assertEquals(
            btc(100_000_000_001),
            readPasted("1,000.00000001", AmountUnit.Btc, unitedStates),
        )
    }

    @Test
    fun `F-98 thousands separators in the wrong places are refused in the US`() {
        assertAllRefused(
            ::readPasted,
            unitedStates,
            listOf("1,00", "10,00", "1,0000", "1000,000", "1,000000", "1,000,00", "1,00,000") +
                listOf("12,34,567.89", ",100", "100,", "1,,000", "1,000,", "1,000,.50") +
                listOf("1.234,567", "0.12,3", "1,00.50"),
        )
    }

    @Test
    fun `F-98 thousands separators in the wrong places are refused in Germany`() {
        assertAllRefused(
            ::readPasted,
            germany,
            listOf("1.00", "1.0000", "1000.000", "1.00.000", ".100", "100.", "1..000", "0,1.2"),
        )
    }

    @Test
    fun `F-98 thousands separators in the wrong places are refused in India`() {
        assertAllRefused(
            ::readPasted,
            india,
            listOf("100,000", "1,234,567.89", "10,000,000", "1,00", "1,00,00", "100,00,000") +
                listOf("1,00,00000", "1,0000,000", "1,,000"),
        )
    }

    @Test
    fun `F-98 pasted decimals follow the same limits as typed ones`() {
        assertEquals(usd(100_001), readPasted("$1,000.01", AmountUnit.Usd, unitedStates))
        assertEquals(null, readPasted("$1,000.001", AmountUnit.Usd, unitedStates))
        assertEquals(btc(1), readPasted("0.00000001", AmountUnit.Btc, unitedStates))
        assertEquals(null, readPasted("0.000000001", AmountUnit.Btc, unitedStates))
    }

    @Test
    fun `F-98 any other pasted text is refused`() {
        assertAllRefused(
            ::readPasted,
            unitedStates,
            listOf("", " ", "$", "abc", "$$5", "5$5", "-5", "-$500.00", "$-5", "+5", "1e5") +
                listOf(
                    "5 5",
                    "1 000",
                    "\u20AC5",
                    "5 USD",
                    "5%",
                    "5\u00B2",
                    ".",
                    ",",
                    "1.2.3",
                    "5 or 6",
                ),
        )
    }

    @Test
    fun `F-97 a typed amount keeps its value when the region changes`() {
        val typed = readTyped("0.5", AmountUnit.Btc, unitedStates)

        assertEquals(btc(50_000_000), typed)
        assertEquals("0,50000000 BTC", btcText(Satoshis(50_000_000), germany))
        assertEquals(typed, readTyped("0,50000000", AmountUnit.Btc, germany))
    }

    @Test
    fun `F-97 the texts of the table are read back to the same USD amount`() {
        assertEquals(usd(1_000_973), readPasted("$10,009.73", AmountUnit.Usd, unitedStates))
        assertEquals(usd(1_000_973), readPasted("$10.009,73", AmountUnit.Usd, germany))
        assertEquals(usd(1_000_973), readPasted("$10,009.73", AmountUnit.Usd, india))
        assertEquals(usd(123_456_789), readPasted("$1,234,567.89", AmountUnit.Usd, unitedStates))
        assertEquals(usd(123_456_789), readPasted("$1.234.567,89", AmountUnit.Usd, germany))
        assertEquals(usd(123_456_789), readPasted("$12,34,567.89", AmountUnit.Usd, india))
    }

    @Test
    fun `F-97 the texts of the table are read back to the same BTC amount`() {
        assertEquals(btc(978_951), readPasted("0.00978951 BTC", AmountUnit.Btc, unitedStates))
        assertEquals(btc(978_951), readPasted("0,00978951 BTC", AmountUnit.Btc, germany))
        assertEquals(btc(978_951), readPasted("0.00978951 BTC", AmountUnit.Btc, india))
    }

    private fun usd(cents: Long): Amount = Amount.Usd(Cents(cents))

    private fun btc(satoshis: Long): Amount = Amount.Btc(Satoshis(satoshis))

    private fun assertAllRefused(
        read: (String, AmountUnit, Region) -> Amount?,
        region: Region,
        texts: List<String>,
    ) {
        val wronglyRead =
            texts.flatMap { text ->
                AmountUnit.entries.mapNotNull { unit ->
                    read(text, unit, region)?.let { "'$text' was read as $it" }
                }
            }
        assertEquals(emptyList(), wronglyRead)
    }
}
