package io.github.vaizakhter.papertrader.money

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Every expected value comes from the words of F-11: at least $5.00 on the USD side, exactly
 * $5.00 is allowed, and only the 100% Sell button is exempt.
 */
class MinimumTest {
    @Test
    fun `F-11 buying for 4 dollars 99 is refused`() {
        assertFalse(meetsMinimum(Side.Buy, Cents(499), wholeBalance = false))
    }

    @Test
    fun `F-11 buying for exactly 5 dollars is allowed`() {
        assertTrue(meetsMinimum(Side.Buy, Cents(500), wholeBalance = false))
    }

    @Test
    fun `F-11 selling for 4 dollars 99 is refused`() {
        assertFalse(meetsMinimum(Side.Sell, Cents(499), wholeBalance = false))
    }

    @Test
    fun `F-11 selling for exactly 5 dollars is allowed`() {
        assertTrue(meetsMinimum(Side.Sell, Cents(500), wholeBalance = false))
    }

    @Test
    fun `F-11 buying with a whole balance of 4 dollars 99 is refused`() {
        assertFalse(meetsMinimum(Side.Buy, Cents(499), wholeBalance = true))
    }

    @Test
    fun `F-11 buying with a whole balance of exactly 5 dollars is allowed`() {
        assertTrue(meetsMinimum(Side.Buy, Cents(500), wholeBalance = true))
    }

    @Test
    fun `F-11 selling a whole balance worth 4 dollars 99 is allowed`() {
        assertTrue(meetsMinimum(Side.Sell, Cents(499), wholeBalance = true))
    }

    @Test
    fun `F-11 selling a whole balance worth exactly 5 dollars is allowed`() {
        assertTrue(meetsMinimum(Side.Sell, Cents(500), wholeBalance = true))
    }

    @Test
    fun `F-11 selling a whole balance worth 40 cents is allowed`() {
        assertTrue(meetsMinimum(Side.Sell, Cents(40), wholeBalance = true))
    }

    @Test
    fun `F-11 selling a whole balance worth 1 cent is allowed`() {
        assertTrue(meetsMinimum(Side.Sell, Cents(1), wholeBalance = true))
    }
}
