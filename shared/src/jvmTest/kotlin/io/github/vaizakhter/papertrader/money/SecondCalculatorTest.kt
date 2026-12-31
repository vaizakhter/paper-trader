package io.github.vaizakhter.papertrader.money

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.fail

class SecondCalculatorTest {
    private val nothing = Fraction.of(0)
    private val oneCent = Fraction.of(1)

    // Good prices are above 0 and at most $1,000,000 (add-live-price). These are both ends,
    // round numbers and their neighbours, the price of the worked examples, and 40 in between.
    private val prices =
        listOf<Long>(1, 2, 3, 7, 99, 100, 101, 9_999, 10_000, 10_001) +
            listOf<Long>(999_999, 1_000_000, 1_000_001, 4_999_999, 5_000_000, 5_107_505) +
            listOf<Long>(9_999_999, 10_000_000, 10_000_001, 33_333_333, 50_000_000) +
            listOf<Long>(66_666_667, 99_999_999, 100_000_000) +
            (0L until 40).map { 1_234_567 + it * 2_469_135 }

    @Test
    fun `MT-2 there are 64 different prices`() {
        assertEquals(64, prices.toSet().size)
    }

    // F-14, F-15, M-3 and M-4: each expected value comes from the second calculator.

    @Test
    fun `MT-2 buying in USD equals the second calculator`() {
        compareAll(Side.Buy) { Amount.Usd(Cents(it)) }
    }

    @Test
    fun `MT-2 buying in BTC equals the second calculator`() {
        compareAll(Side.Buy) { Amount.Btc(Satoshis(it)) }
    }

    @Test
    fun `MT-2 selling in USD equals the second calculator`() {
        compareAll(Side.Sell) { Amount.Usd(Cents(it)) }
    }

    @Test
    fun `MT-2 selling in BTC equals the second calculator`() {
        compareAll(Side.Sell) { Amount.Btc(Satoshis(it)) }
    }

    @Test
    fun `MT-2 random large amounts equal the second calculator`() {
        val seed = Random.nextLong()
        println("MT-2 seed: $seed")
        val random = Random(seed)
        repeat(100_000) {
            val price = Price(random.nextLong(1, 100_000_001))
            // At most 92,233,720,368 of either unit, so that no sum overflows (F-16).
            val size = random.nextLong(1, 92_233_720_369)
            val amount =
                if (random.nextBoolean()) Amount.Usd(Cents(size)) else Amount.Btc(Satoshis(size))
            val side = if (random.nextBoolean()) Side.Buy else Side.Sell
            compare(side, amount, price, "seed $seed")
        }
    }

    // The second calculator itself, against "Worked money examples".

    @Test
    fun `MT-2 the second calculator matches the worked examples`() {
        fun calculate(
            side: Side,
            amount: Amount,
        ) = SecondCalculator.quote(side, amount, Price(5_107_505))

        fun ok(
            usd: Long,
            btc: Long,
        ): Quote = Quote.Ok(Cents(usd), Satoshis(btc))

        assertEquals(ok(50_000, 978_951), calculate(Side.Buy, Amount.Usd(Cents(50_000))))
        assertEquals(ok(51_076, 1_000_000), calculate(Side.Buy, Amount.Btc(Satoshis(1_000_000))))
        assertEquals(ok(20_000, 391_581), calculate(Side.Sell, Amount.Usd(Cents(20_000))))
        assertEquals(ok(10_000, 195_791), calculate(Side.Sell, Amount.Usd(Cents(10_000))))
        assertEquals(
            ok(1_021_501, 20_000_000),
            calculate(Side.Buy, Amount.Btc(Satoshis(20_000_000))),
        )
        assertEquals(ok(25_537, 500_000), calculate(Side.Sell, Amount.Btc(Satoshis(500_000))))
    }

    private fun compareAll(
        side: Side,
        amountOf: (Long) -> Amount,
    ) {
        for (cents in prices) {
            for (size in 1L..2_999) {
                compare(side, amountOf(size), Price(cents), "price list")
            }
        }
    }

    private fun compare(
        side: Side,
        amount: Amount,
        price: Price,
        source: String,
    ) {
        val expected = SecondCalculator.quote(side, amount, price)
        val actual = quote(side, amount, price)
        if (actual != expected) {
            fail("$side $amount at $price: expected $expected, but was $actual ($source)")
        }
        if (actual is Quote.Ok) {
            val loss = SecondCalculator.lossInCents(side, actual, price)
            if (loss < nothing || loss >= oneCent) {
                fail("M-3: $side $amount at $price loses $loss cents ($source)")
            }
        }
    }
}
