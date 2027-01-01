package io.github.vaizakhter.papertrader.money

import kotlin.test.Test
import kotlin.test.assertEquals

/** Expected parts: the examples of F-80, and the separators of "Region examples". */
class SpokenAmountTest {
    @Test
    fun `F-80 dollars and cents are read apart and round amounts have no cents`() {
        val amounts =
            listOf(
                1_000_973L to SpokenUsd("10,009", "73"),
                973L to SpokenUsd("9", "73"),
                950_000L to SpokenUsd("9,500", null),
                5_107_505L to SpokenUsd("51,075", "05"),
                10L to SpokenUsd("0", "10"),
                0L to SpokenUsd("0", null),
            )

        val spoken = amounts.map { (cents, _) -> spokenUsd(usdText(Cents(cents), unitedStates)) }

        assertEquals(amounts.map { it.second }, spoken)
    }

    @Test
    fun `F-80 F-96 spoken amounts keep the separators of every region`() {
        for (region in allRegions) {
            val usd = spokenUsd(usdText(Cents(1_000_973), region))
            val btc = spokenBtc(btcText(Satoshis(998_003), region))

            assertEquals(SpokenUsd("10${region.thousands}009", "73"), usd)
            assertEquals("0${region.decimalPoint}00998003", btc)
            val half = spokenBtc(btcText(Satoshis(50_000_000), region))
            assertEquals("0${region.decimalPoint}50000000", half)
        }
    }
}
