package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.money.SpokenUsd
import io.github.vaizakhter.papertrader.price.PriceStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Expected parts: the words of F-80. */
class HomeStateTest {
    @Test
    fun `F-80 every amount of Home has its own spoken value`() {
        val line = PortfolioLine.Up("$9.73")
        val home = Portfolio.Ready("$10,009.73", false, line, "$9,500.00", "0.00998003 BTC")

        assertEquals(SpokenUsd("10,009", "73"), home.spokenTotal)
        assertEquals(SpokenUsd("9", "73"), line.spoken)
        assertEquals(SpokenUsd("7", "95"), PortfolioLine.Down("$7.95").spoken)
        assertEquals(SpokenUsd("0", null), PortfolioLine.Same("$0.00").spoken)
        assertEquals(SpokenUsd("9,500", null), home.spokenUsd)
        assertEquals("0.00998003", home.spokenBtc)
    }

    @Test
    fun `F-80 the price is read in whole dollars and not at all before it is known`() {
        val known = PriceCard("$51,075.05", PriceDirection.Up, PriceStatus.Live, null)

        assertEquals("51,075", known.spokenDollars)
        assertNull(known.copy(price = null).spokenDollars)
    }
}
