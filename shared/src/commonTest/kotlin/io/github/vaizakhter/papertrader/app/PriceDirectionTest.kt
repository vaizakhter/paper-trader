package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.price.PriceStatus
import io.github.vaizakhter.papertrader.price.ShownPrice
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Expected directions: the "▲ and ▼" rule of 3.3. */
class PriceDirectionTest {
    @Test
    fun `3_3 a higher price points up and a lower price points down`() {
        assertEquals(PriceDirection.Up, directionAfter(null, live(100), live(101)))
        assertEquals(PriceDirection.Down, directionAfter(null, live(100), live(99)))
    }

    @Test
    fun `3_3 there is no arrow before a second price arrives`() {
        val none = ShownPrice(PriceStatus.Connecting, lastPrice = null)

        assertNull(directionAfter(null, none, live(100)))
    }

    @Test
    fun `3_3 the same price again keeps the arrow`() {
        assertEquals(
            PriceDirection.Down,
            directionAfter(PriceDirection.Down, live(100), live(100)),
        )
    }

    @Test
    fun `3_3 a price that is not live has no arrow`() {
        val lost = ShownPrice(PriceStatus.Reconnecting, Price(100))

        assertNull(directionAfter(PriceDirection.Up, live(100), lost))
    }

    private fun live(cents: Long) = ShownPrice(PriceStatus.Live, Price(cents))
}
