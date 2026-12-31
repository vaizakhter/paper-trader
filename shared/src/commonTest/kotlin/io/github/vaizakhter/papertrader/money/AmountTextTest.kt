package io.github.vaizakhter.papertrader.money

import kotlin.test.Test
import kotlin.test.assertEquals

/** Expected texts: "Region examples", and by hand from F-96. */
class AmountTextTest {
    @Test
    fun `F-96 the United States row of the table`() {
        assertEquals("$10,009.73", usdText(Cents(1_000_973), unitedStates))
        assertEquals("$1,234,567.89", usdText(Cents(123_456_789), unitedStates))
        assertEquals("0.00978951 BTC", btcText(Satoshis(978_951), unitedStates))
    }

    @Test
    fun `F-96 the Germany row of the table`() {
        assertEquals("$10.009,73", usdText(Cents(1_000_973), germany))
        assertEquals("$1.234.567,89", usdText(Cents(123_456_789), germany))
        assertEquals("0,00978951 BTC", btcText(Satoshis(978_951), germany))
    }

    @Test
    fun `F-96 the India row of the table`() {
        assertEquals("$10,009.73", usdText(Cents(1_000_973), india))
        assertEquals("$12,34,567.89", usdText(Cents(123_456_789), india))
        assertEquals("0.00978951 BTC", btcText(Satoshis(978_951), india))
    }

    @Test
    fun `F-96 other separators of a region are used as they are`() {
        assertEquals("$1\u202F234\u202F567,89", usdText(Cents(123_456_789), france))
        assertEquals("$1\u2019234\u2019567.89", usdText(Cents(123_456_789), switzerland))
        assertEquals("$1\u066C234\u066C567\u066B89", usdText(Cents(123_456_789), arabic))
    }

    @Test
    fun `F-96 USD always has 2 decimals`() {
        assertEquals("$0.00", usdText(Cents(0), unitedStates))
        assertEquals("$0.01", usdText(Cents(1), unitedStates))
        assertEquals("$0.10", usdText(Cents(10), unitedStates))
        assertEquals("$0.99", usdText(Cents(99), unitedStates))
        assertEquals("$1.00", usdText(Cents(100), unitedStates))
    }

    @Test
    fun `F-96 BTC always has 8 decimals`() {
        // 0.00000000 BTC is from F-73.
        assertEquals("0.00000000 BTC", btcText(Satoshis(0), unitedStates))
        assertEquals("0.00000001 BTC", btcText(Satoshis(1), unitedStates))
        assertEquals("0.50000000 BTC", btcText(Satoshis(50_000_000), unitedStates))
        assertEquals("0.99999999 BTC", btcText(Satoshis(99_999_999), unitedStates))
        assertEquals("1.00000000 BTC", btcText(Satoshis(100_000_000), unitedStates))
    }

    @Test
    fun `F-96 groups of 3 at every size`() {
        assertEquals("$999.00", usdText(Cents(99_900), unitedStates))
        assertEquals("$1,000.00", usdText(Cents(100_000), unitedStates))
        assertEquals("$99,999.00", usdText(Cents(9_999_900), unitedStates))
        assertEquals("$100,000.00", usdText(Cents(10_000_000), unitedStates))
        assertEquals("$999,999.00", usdText(Cents(99_999_900), unitedStates))
        assertEquals("$1,000,000.00", usdText(Cents(100_000_000), unitedStates))
        assertEquals("$10,000,000.00", usdText(Cents(1_000_000_000), unitedStates))
    }

    @Test
    fun `F-96 groups of 3 and then 2 at every size`() {
        assertEquals("$999.00", usdText(Cents(99_900), india))
        assertEquals("$1,000.00", usdText(Cents(100_000), india))
        assertEquals("$99,999.00", usdText(Cents(9_999_900), india))
        assertEquals("$1,00,000.00", usdText(Cents(10_000_000), india))
        assertEquals("$99,99,999.00", usdText(Cents(999_999_900), india))
        assertEquals("$1,00,00,000.00", usdText(Cents(1_000_000_000), india))
    }

    @Test
    fun `F-96 whole BTC has groups and its decimals have none`() {
        assertEquals("1,000.00000001 BTC", btcText(Satoshis(100_000_000_001), unitedStates))
        assertEquals("1.000,00000001 BTC", btcText(Satoshis(100_000_000_001), germany))
        assertEquals("1,00,000.00000001 BTC", btcText(Satoshis(10_000_000_000_001), india))
    }

    @Test
    fun `F-96 a minus goes before the dollar sign`() {
        // -$500.00 is from F-96.
        assertEquals("-$500.00", usdText(Cents(-50_000), unitedStates))
        assertEquals("-$0.01", usdText(Cents(-1), unitedStates))
        assertEquals("-$999.00", usdText(Cents(-99_900), unitedStates))
        assertEquals("-$1.234.567,89", usdText(Cents(-123_456_789), germany))
        assertEquals("-$12,34,567.89", usdText(Cents(-123_456_789), india))
    }

    @Test
    fun `F-96 a minus goes before the BTC amount`() {
        assertEquals("-0.00000001 BTC", btcText(Satoshis(-1), unitedStates))
        assertEquals("-0,00978951 BTC", btcText(Satoshis(-978_951), germany))
    }

    // The 64-bit limits: 9,223,372,036,854,775,807 and, below 0, ...808.

    @Test
    fun `F-96 the largest USD amounts keep every digit`() {
        assertEquals(
            "$92,233,720,368,547,758.07",
            usdText(Cents(Long.MAX_VALUE), unitedStates),
        )
        assertEquals(
            "$92,23,37,20,36,85,47,758.07",
            usdText(Cents(Long.MAX_VALUE), india),
        )
        assertEquals(
            "-$92,233,720,368,547,758.08",
            usdText(Cents(Long.MIN_VALUE), unitedStates),
        )
    }

    @Test
    fun `F-96 the largest BTC amounts keep every digit`() {
        assertEquals(
            "92,233,720,368.54775807 BTC",
            btcText(Satoshis(Long.MAX_VALUE), unitedStates),
        )
        assertEquals(
            "-92.233.720.368,54775808 BTC",
            btcText(Satoshis(Long.MIN_VALUE), germany),
        )
    }

    @Test
    fun `F-96 a price follows the region`() {
        assertEquals("$51,075.05", priceText(Price(5_107_505), unitedStates))
        assertEquals("$51.075,05", priceText(Price(5_107_505), germany))
        assertEquals("$0.01", priceText(Price(1), unitedStates))
        assertEquals("$10,00,000.00", priceText(Price(100_000_000), india))
    }
}
