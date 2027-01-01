package io.github.vaizakhter.papertrader.money

import kotlin.test.Test
import kotlin.test.assertEquals

/** Expected values by hand from F-10: 25% and 50% and 75% round down, and 100% is everything. */
class BalancesTest {
    @Test
    fun `F-10 quarters of a balance are rounded down`() {
        // 978,951: a quarter is 244,737.75, a half 489,475.5 and three quarters 734,213.25.
        assertEquals(
            listOf(0L, 244_737L, 489_475L, 734_213L, 978_951L),
            (0..4).map { quartersOf(978_951, it) },
        )
        assertEquals(listOf(0L, 0L, 1L, 2L, 3L), (0..4).map { quartersOf(3, it) })
        assertEquals(listOf(0L, 0L, 0L, 0L, 0L), (0..4).map { quartersOf(0, it) })
    }

    @Test
    fun `F-16 quarters of the largest balance fit in 64 bits`() {
        // 9,223,372,036,854,775,807 x 3 / 4 = 6,917,529,027,641,081,855.25
        assertEquals(6_917_529_027_641_081_855, quartersOf(Long.MAX_VALUE, 3))
        assertEquals(Long.MAX_VALUE, quartersOf(Long.MAX_VALUE, 4))
    }
}
