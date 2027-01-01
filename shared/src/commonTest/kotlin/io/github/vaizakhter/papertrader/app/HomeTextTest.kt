package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.money.allRegions
import kotlin.test.Test
import kotlin.test.assertEquals

class HomeTextTest {
    // Source: the $10,000 of "Start fresh", written as "Region examples" separates thousands.
    @Test
    fun `F-96 the starting balance of the question follows the region, without cents`() {
        assertEquals(
            listOf("$10,000", "$10.000", "$10,000", "$10\u202F000", "$10\u2019000", "$10\u066C000"),
            allRegions.map(::startingBalanceText),
        )
    }
}
