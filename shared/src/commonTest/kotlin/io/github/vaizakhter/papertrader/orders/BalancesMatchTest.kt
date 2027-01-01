package io.github.vaizakhter.papertrader.orders

import io.github.vaizakhter.papertrader.money.Balances
import io.github.vaizakhter.papertrader.money.Cents
import io.github.vaizakhter.papertrader.money.Satoshis
import io.github.vaizakhter.papertrader.storage.SaveResult
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

internal class BalancesMatchTest {
    // $6,000.00 less $5,107.51 for 0.1 BTC, as in `savedOrder`.
    private val before = Balances(Cents(600_000), Satoshis(0))
    private val after = Balances(Cents(89_249), Satoshis(10_000_000))
    private val filled = SaveResult.Filled(savedOrder)

    @Test
    fun `V-9 a new trade must move the balances`() {
        assertTrue(balancesMatch(before, filled, after))
        assertFalse(balancesMatch(before, filled, before))
    }

    @Test
    fun `V-9 F-66 a key that was saved before must not move the balances again`() {
        val afterTwice = Balances(Cents(89_249 - 510_751), Satoshis(20_000_000))

        assertTrue(balancesMatch(after, filled, after))
        assertFalse(balancesMatch(after, filled, afterTwice))
    }
}
