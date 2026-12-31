package io.github.vaizakhter.papertrader.money

import java.time.LocalDate
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

class AmountTextRandomTest {
    @Test
    fun `F-97 a random USD amount is read back unchanged in every region`() {
        forRandomValues { value, region, seed ->
            val shown = usdText(Cents(value), region)
            val typed = shown.removePrefix("$").replace(region.thousands.toString(), "")
            val expected = Amount.Usd(Cents(value))

            assertEquals(expected, readPasted(shown, AmountUnit.Usd, region), "$shown, $seed")
            assertEquals(expected, readTyped(typed, AmountUnit.Usd, region), "$typed, $seed")
        }
    }

    @Test
    fun `F-97 a random BTC amount is read back unchanged in every region`() {
        forRandomValues { value, region, seed ->
            // F-98 does not say if " BTC" may be pasted.
            val shown = btcText(Satoshis(value), region).removeSuffix(" BTC")
            val typed = shown.replace(region.thousands.toString(), "")
            val expected = Amount.Btc(Satoshis(value))

            assertEquals(expected, readPasted(shown, AmountUnit.Btc, region), "$shown, $seed")
            assertEquals(expected, readTyped(typed, AmountUnit.Btc, region), "$typed, $seed")
        }
    }

    // Expected dates: Java's calendar.
    @Test
    fun `F-96 every day from 2017 to 2100 has the right date`() {
        val names = "Jan Feb Mar Apr May Jun Jul Aug Sep Oct Nov Dec".split(" ")
        val utc = germany.copy(offsetAt = { 0.hours })
        var day = LocalDate.of(2017, 1, 1)
        while (day.year <= 2100) {
            val midnight = Instant.fromEpochSeconds(day.toEpochDay() * 86_400)
            val expected = "${day.dayOfMonth} ${names[day.monthValue - 1]} ${day.year}"

            // F-96 does not say if day 1 is "1" or "01", so a zero in front is not checked.
            assertEquals(expected, dateText(midnight, utc).removePrefix("0"))

            day = day.plusDays(1)
        }
    }

    private fun forRandomValues(check: (value: Long, region: Region, seed: String) -> Unit) {
        val seed = Random.nextLong()
        println("Round trip seed: $seed")
        val random = Random(seed)
        repeat(20_000) {
            // Without the shift, almost every random number would have 17 digits or more.
            val value = random.nextLong(Long.MAX_VALUE) shr random.nextInt(63)
            for (region in allRegions) {
                check(value, region, "seed $seed")
            }
        }
    }
}
