package io.github.vaizakhter.papertrader.money

import kotlin.test.Test
import kotlin.test.assertEquals

/** The builder's addition to QuoteTest: only the BTC side is 0 (design, decision 1). */
class QuoteTooSmallTest {
    @Test
    fun `F-14 buying for 1 cent just above 1000000 dollars is too small`() {
        // Hand: 100,000,000 / 100,000,001 = 0.99999999 satoshis, rounded down to 0.
        val result = quote(Side.Buy, Amount.Usd(Cents(1)), Price(100_000_001))

        assertEquals(Quote.TooSmall, result)
    }
}
