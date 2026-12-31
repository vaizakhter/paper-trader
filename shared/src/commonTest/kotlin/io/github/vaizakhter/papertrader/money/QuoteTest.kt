package io.github.vaizakhter.papertrader.money

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Every sum is cents x 100,000,000 / price for BTC, and satoshis x price / 100,000,000 for USD.
 * "Hand" means calculated by hand from the requirement, with the exact result before rounding.
 */
class QuoteTest {
    // The price of "Worked money examples": $51,075.05.
    private val examplePrice = Price(5_107_505)

    // The lowest and highest good price: above zero and at most $1,000,000 (add-live-price).
    private val lowestPrice = Price(1)
    private val highestPrice = Price(100_000_000)

    // 31,252,369 x 295,125,532,303 = 9,223,372,036,854,775,807, the largest 64-bit number.
    private val priceAtLimit = Price(31_252_369)
    private val satoshisAtLimit = 295_125_532_303

    // "Worked money examples": both sides come from the table.

    @Test
    fun `F-14 buying for 500 dollars gives the BTC of the worked example`() {
        assertEquals(ok(usd = 50_000, btc = 978_951), buyUsd(50_000))
    }

    @Test
    fun `F-14 buying 1 hundredth of a BTC costs the USD of the worked example`() {
        assertEquals(ok(usd = 51_076, btc = 1_000_000), buyBtc(1_000_000))
    }

    @Test
    fun `F-15 selling for 200 dollars uses the BTC of the worked example`() {
        assertEquals(ok(usd = 20_000, btc = 391_581), sellUsd(20_000))
    }

    @Test
    fun `F-15 selling for 100 dollars uses the BTC of the worked example`() {
        assertEquals(ok(usd = 10_000, btc = 195_791), sellUsd(10_000))
    }

    @Test
    fun `F-14 buying 2 tenths of a BTC costs the USD of the worked example`() {
        assertEquals(ok(usd = 1_021_501, btc = 20_000_000), buyBtc(20_000_000))
    }

    @Test
    fun `F-15 selling 5 thousandths of a BTC gives the USD of the worked example`() {
        assertEquals(ok(usd = 25_537, btc = 500_000), sellBtc(500_000))
    }

    // A sum without a remainder is not rounded. Hand: at $50,000.00, $500.00 is 0.01 BTC.

    @Test
    fun `F-14 buying in USD without a remainder is exact`() {
        assertEquals(ok(usd = 50_000, btc = 1_000_000), buyUsd(50_000, Price(5_000_000)))
    }

    @Test
    fun `F-14 buying in BTC without a remainder is exact`() {
        assertEquals(ok(usd = 50_000, btc = 1_000_000), buyBtc(1_000_000, Price(5_000_000)))
    }

    @Test
    fun `F-15 selling in USD without a remainder is exact`() {
        assertEquals(ok(usd = 50_000, btc = 1_000_000), sellUsd(50_000, Price(5_000_000)))
    }

    @Test
    fun `F-15 selling in BTC without a remainder is exact`() {
        assertEquals(ok(usd = 50_000, btc = 1_000_000), sellBtc(1_000_000, Price(5_000_000)))
    }

    // The lowest and highest price (MT-1).

    @Test
    fun `F-14 buying in USD works at the lowest price`() {
        // Hand: 50,000 cents buy 50,000 BTC at 1 cent for 1 BTC.
        assertEquals(ok(usd = 50_000, btc = 5_000_000_000_000), buyUsd(50_000, lowestPrice))
    }

    @Test
    fun `F-14 buying 1 satoshi at the lowest price costs 1 cent`() {
        // Hand: 0.00000001 cents, rounded up.
        assertEquals(ok(usd = 1, btc = 1), buyBtc(1, lowestPrice))
    }

    @Test
    fun `F-14 buying for 1 cent at the highest price gives 1 satoshi`() {
        // Hand: 1 x 100,000,000 / 100,000,000 = 1.
        assertEquals(ok(usd = 1, btc = 1), buyUsd(1, highestPrice))
    }

    @Test
    fun `F-15 selling for 1 cent at the highest price uses 1 satoshi`() {
        // Hand: 1 x 100,000,000 / 100,000,000 = 1.
        assertEquals(ok(usd = 1, btc = 1), sellUsd(1, highestPrice))
    }

    // Too small: one side would be 0 (design, decision 1).

    @Test
    fun `F-15 selling 19 satoshis is too small`() {
        // Hand: 19 x 5,107,505 / 100,000,000 = 0.97 cents, rounded down to 0.
        assertEquals(Quote.TooSmall, sellBtc(19))
    }

    @Test
    fun `F-15 selling 20 satoshis gives 1 cent`() {
        // Hand: 20 x 5,107,505 / 100,000,000 = 1.02 cents.
        assertEquals(ok(usd = 1, btc = 20), sellBtc(20))
    }

    @Test
    fun `F-15 selling 1 satoshi just under the highest price is too small`() {
        // Hand: 99,999,999 / 100,000,000 = 0.99999999 cents, rounded down to 0.
        assertEquals(Quote.TooSmall, sellBtc(1, Price(99_999_999)))
    }

    @Test
    fun `F-15 selling 1 satoshi at the highest price gives 1 cent`() {
        // Hand: 100,000,000 / 100,000,000 = 1 cent exactly.
        assertEquals(ok(usd = 1, btc = 1), sellBtc(1, highestPrice))
    }

    // An amount of 0 makes both sides 0.

    @Test
    fun `F-14 buying for 0 dollars is too small`() {
        assertEquals(Quote.TooSmall, buyUsd(0))
    }

    @Test
    fun `F-14 buying 0 BTC is too small`() {
        assertEquals(Quote.TooSmall, buyBtc(0))
    }

    @Test
    fun `F-15 selling for 0 dollars is too small`() {
        assertEquals(Quote.TooSmall, sellUsd(0))
    }

    @Test
    fun `F-15 selling 0 BTC is too small`() {
        assertEquals(Quote.TooSmall, sellBtc(0))
    }

    // F-13. Hand: 300,070,000,001 x 30,000,001 = 9,002,100,300,100,000,001. That is
    // 90,021,003,001 cents and a remainder of 1, which a floating-point number cannot hold.

    @Test
    fun `F-13 a remainder of 1 in a very large purchase still rounds up`() {
        assertEquals(
            ok(usd = 90_021_003_002, btc = 300_070_000_001),
            buyBtc(300_070_000_001, Price(30_000_001)),
        )
    }

    @Test
    fun `F-13 a remainder of 1 in a very large sale rounds down`() {
        assertEquals(
            ok(usd = 90_021_003_001, btc = 300_070_000_001),
            sellBtc(300_070_000_001, Price(30_000_001)),
        )
    }

    // F-16 with design decision 2: multiply first, and check the overflow before multiplying.
    // For USD amounts, hand: the largest 64-bit number / 100,000,000 = 92,233,720,368.54.

    @Test
    fun `F-16 buying for the largest USD amount that fits works`() {
        // At $1,000,000.00, 1 cent is 1 satoshi.
        assertEquals(
            ok(usd = 92_233_720_368, btc = 92_233_720_368),
            buyUsd(92_233_720_368, highestPrice),
        )
    }

    @Test
    fun `F-16 buying for 1 cent above the largest USD amount is rejected`() {
        assertEquals(Quote.Overflow, buyUsd(92_233_720_369, highestPrice))
    }

    @Test
    fun `F-16 selling for the largest USD amount that fits works`() {
        // At $1,000,000.00, 1 cent is 1 satoshi. Nothing is added, so nothing overflows.
        assertEquals(
            ok(usd = 92_233_720_368, btc = 92_233_720_368),
            sellUsd(92_233_720_368, highestPrice),
        )
    }

    @Test
    fun `F-16 selling for 1 cent above the largest USD amount is rejected`() {
        assertEquals(Quote.Overflow, sellUsd(92_233_720_369, highestPrice))
    }

    @Test
    fun `F-16 buying in BTC up to exactly the largest number works`() {
        // Hand: 9,223,372,036,854,775,807 / 100,000,000 = 92,233,720,368.54 cents, rounded up.
        assertEquals(
            ok(usd = 92_233_720_369, btc = satoshisAtLimit),
            buyBtc(satoshisAtLimit, priceAtLimit),
        )
    }

    @Test
    fun `F-16 buying 1 satoshi above the largest number is rejected`() {
        assertEquals(Quote.Overflow, buyBtc(satoshisAtLimit + 1, priceAtLimit))
    }

    @Test
    fun `F-16 selling in BTC up to exactly the largest number works`() {
        // Hand: 9,223,372,036,854,775,807 / 100,000,000 = 92,233,720,368.54 cents, rounded down.
        assertEquals(
            ok(usd = 92_233_720_368, btc = satoshisAtLimit),
            sellBtc(satoshisAtLimit, priceAtLimit),
        )
    }

    @Test
    fun `F-16 selling 1 satoshi above the largest number is rejected`() {
        assertEquals(Quote.Overflow, sellBtc(satoshisAtLimit + 1, priceAtLimit))
    }

    // A 64-bit number starts again after 18,446,744,073,709,551,616, so these products would
    // look like small positive numbers. Hand: 184,467,440,738 x 100,000,000 is 90,448,384 above
    // it, and 590,251,064,607 x 31,252,369 is 31,252,367 above it.

    @Test
    fun `F-16 a USD amount that wraps around to a positive number is rejected`() {
        assertEquals(Quote.Overflow, buyUsd(184_467_440_738))
        assertEquals(Quote.Overflow, sellUsd(184_467_440_738))
    }

    @Test
    fun `F-16 a BTC amount that wraps around to a positive number is rejected`() {
        assertEquals(Quote.Overflow, buyBtc(590_251_064_607, priceAtLimit))
        assertEquals(Quote.Overflow, sellBtc(590_251_064_607, priceAtLimit))
    }

    @Test
    fun `F-16 the largest possible amount is rejected`() {
        assertEquals(Quote.Overflow, buyUsd(Long.MAX_VALUE))
        assertEquals(Quote.Overflow, buyBtc(Long.MAX_VALUE))
        assertEquals(Quote.Overflow, sellUsd(Long.MAX_VALUE))
        assertEquals(Quote.Overflow, sellBtc(Long.MAX_VALUE))
    }

    // F-11: the USD side that the minimum is measured on. The sums do not refuse a small order
    // themselves: they only know "too small" when one side would be 0 (design, decision 1).

    @Test
    fun `F-11 amounts around 5 dollars keep their exact USD side`() {
        // Hand: 9,769.94, 9,789.52 and 9,809.09 satoshis, rounded down.
        assertEquals(ok(usd = 499, btc = 9_769), buyUsd(499))
        assertEquals(ok(usd = 500, btc = 9_789), buyUsd(500))
        assertEquals(ok(usd = 501, btc = 9_809), buyUsd(501))
    }

    @Test
    fun `F-11 a purchase in BTC reaches 5 dollars with its rounded up cost`() {
        // Hand: 498.95 and 499.003 cents, rounded up.
        assertEquals(ok(usd = 499, btc = 9_769), buyBtc(9_769))
        assertEquals(ok(usd = 500, btc = 9_770), buyBtc(9_770))
    }

    @Test
    fun `F-11 a sale in BTC reaches 5 dollars with its rounded down proceeds`() {
        // Hand: 499.97 and 500.02 cents, rounded down.
        assertEquals(ok(usd = 499, btc = 9_789), sellBtc(9_789))
        assertEquals(ok(usd = 500, btc = 9_790), sellBtc(9_790))
    }

    @Test
    fun `F-11 a balance worth 40 cents has a sale price`() {
        // Hand: 784 x 5,107,505 / 100,000,000 = 40.04 cents.
        assertEquals(ok(usd = 40, btc = 784), sellBtc(784))
    }

    // M-3. The loss is counted in 100,000,000ths of a cent, so it is a whole number.

    @Test
    fun `M-3 a purchase never gains and costs less than 1 cent`() {
        for (price in listOf(lowestPrice, examplePrice, Price(99_999_999), highestPrice)) {
            for (amount in listOf(1L, 99, 499, 500, 1_000_000, 99_999_998)) {
                for (quote in listOf(buyUsd(amount, price), buyBtc(amount, price))) {
                    val trade = assertOk(quote)
                    val loss = trade.usd.value * 100_000_000 - trade.btc.value * price.cents
                    assertTrue(loss in 0 until 100_000_000, "$trade at $price loses $loss")
                }
            }
        }
    }

    @Test
    fun `M-3 a sale never gains and costs less than 1 cent`() {
        for (price in listOf(examplePrice, Price(99_999_999), highestPrice)) {
            for (amount in listOf(20L, 99, 499, 500, 1_000_000, 99_999_998)) {
                for (quote in listOf(sellUsd(amount, price), sellBtc(amount, price))) {
                    val trade = assertOk(quote)
                    val loss = trade.btc.value * price.cents - trade.usd.value * 100_000_000
                    assertTrue(loss in 0 until 100_000_000, "$trade at $price loses $loss")
                }
            }
        }
    }

    // M-4: the side that the user typed comes back unchanged.

    @Test
    fun `M-4 a typed USD amount is executed exactly`() {
        for (cents in listOf(500L, 50_000, 50_001, 999_999)) {
            assertEquals(Cents(cents), assertOk(buyUsd(cents)).usd)
            assertEquals(Cents(cents), assertOk(sellUsd(cents)).usd)
        }
    }

    @Test
    fun `M-4 a typed BTC amount is executed exactly`() {
        for (satoshis in listOf(9_790L, 978_951, 1_000_000, 19_579_031)) {
            assertEquals(Satoshis(satoshis), assertOk(buyBtc(satoshis)).btc)
            assertEquals(Satoshis(satoshis), assertOk(sellBtc(satoshis)).btc)
        }
    }

    // M-5: the whole balance is one side of the sum, so nothing of it is left.

    @Test
    fun `M-5 buying with all of 10000 dollars spends every cent`() {
        // Hand: 1,000,000 x 100,000,000 / 5,107,505 = 19,579,031.2 satoshis, rounded down.
        assertEquals(ok(usd = 1_000_000, btc = 19_579_031), buyUsd(1_000_000))
    }

    @Test
    fun `M-5 selling a whole BTC balance uses every satoshi`() {
        // Hand: 19,579,031 x 5,107,505 / 100,000,000 = 999,999.99 cents, rounded down.
        assertEquals(ok(usd = 999_999, btc = 19_579_031), sellBtc(19_579_031))
    }

    private fun ok(
        usd: Long,
        btc: Long,
    ): Quote = Quote.Ok(Cents(usd), Satoshis(btc))

    private fun assertOk(quote: Quote): Quote.Ok {
        assertTrue(quote is Quote.Ok, "Expected a result, but was $quote")
        return quote
    }

    private fun buyUsd(
        cents: Long,
        price: Price = examplePrice,
    ): Quote = quote(Side.Buy, Amount.Usd(Cents(cents)), price)

    private fun buyBtc(
        satoshis: Long,
        price: Price = examplePrice,
    ): Quote = quote(Side.Buy, Amount.Btc(Satoshis(satoshis)), price)

    private fun sellUsd(
        cents: Long,
        price: Price = examplePrice,
    ): Quote = quote(Side.Sell, Amount.Usd(Cents(cents)), price)

    private fun sellBtc(
        satoshis: Long,
        price: Price = examplePrice,
    ): Quote = quote(Side.Sell, Amount.Btc(Satoshis(satoshis)), price)
}
