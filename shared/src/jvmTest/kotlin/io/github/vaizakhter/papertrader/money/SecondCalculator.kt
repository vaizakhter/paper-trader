package io.github.vaizakhter.papertrader.money

import java.math.BigInteger

/** Source: the words of F-14 and F-15, not the formula in the design (MT-2). */
internal object SecondCalculator {
    private val centsInADollar = Fraction.of(100)
    private val satoshisInABitcoin = Fraction.of(100_000_000)

    fun quote(
        side: Side,
        amount: Amount,
        price: Price,
    ): Quote {
        val dollarsForOneBitcoin = Fraction.of(price.cents) / centsInADollar
        val (usd, btc) =
            when (amount) {
                is Amount.Usd -> {
                    val dollars = Fraction.of(amount.cents.value) / centsInADollar
                    val satoshis = dollars / dollarsForOneBitcoin * satoshisInABitcoin
                    val rounded =
                        when (side) {
                            Side.Buy -> satoshis.roundedDown()
                            Side.Sell -> satoshis.roundedUp()
                        }
                    amount.cents.value to rounded
                }

                is Amount.Btc -> {
                    val bitcoins = Fraction.of(amount.satoshis.value) / satoshisInABitcoin
                    val cents = bitcoins * dollarsForOneBitcoin * centsInADollar
                    val rounded =
                        when (side) {
                            Side.Buy -> cents.roundedUp()
                            Side.Sell -> cents.roundedDown()
                        }
                    rounded to amount.satoshis.value
                }
            }
        return if (usd == 0L || btc == 0L) {
            Quote.TooSmall
        } else {
            Quote.Ok(Cents(usd), Satoshis(btc))
        }
    }

    fun lossInCents(
        side: Side,
        trade: Quote.Ok,
        price: Price,
    ): Fraction {
        val usd = Fraction.of(trade.usd.value)
        val worth = Fraction.of(trade.btc.value) / satoshisInABitcoin * Fraction.of(price.cents)
        return when (side) {
            Side.Buy -> usd - worth
            Side.Sell -> worth - usd
        }
    }
}

internal class Fraction private constructor(
    private val top: BigInteger,
    private val bottom: BigInteger,
) : Comparable<Fraction> {
    operator fun times(other: Fraction) = Fraction(top * other.top, bottom * other.bottom)

    operator fun div(other: Fraction) = Fraction(top * other.bottom, bottom * other.top)

    operator fun minus(other: Fraction) =
        Fraction(top * other.bottom - other.top * bottom, bottom * other.bottom)

    override fun compareTo(other: Fraction): Int =
        (top * other.bottom).compareTo(other.top * bottom)

    // BigInteger rounds towards 0, so this is wrong for a fraction below 0.
    fun roundedDown(): Long = (top / bottom).longValueExact()

    fun roundedUp(): Long {
        val down = roundedDown()
        return if (of(down) < this) down + 1 else down
    }

    override fun toString(): String = "$top/$bottom"

    companion object {
        fun of(whole: Long) = Fraction(BigInteger.valueOf(whole), BigInteger.ONE)
    }
}
