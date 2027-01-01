package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.money.Cents
import io.github.vaizakhter.papertrader.money.timeText
import io.github.vaizakhter.papertrader.money.usdText
import platform.Foundation.NSLocale
import platform.Foundation.NSNumber
import platform.Foundation.NSNumberFormatter
import platform.Foundation.NSNumberFormatterDecimalStyle
import platform.Foundation.NSTimeZone
import platform.Foundation.availableLocaleIdentifiers
import platform.Foundation.timeZoneWithName
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class PhoneRegionTest {
    private val amount = Cents(123_456_789)

    // The India example is in F-96. Germany is from Unicode's region data (CLDR).
    @Test
    fun `F-96 amounts use the separators and groups of the region`() {
        val expected =
            mapOf(
                "en_US" to "$1,234,567.89",
                "en_IN" to "$12,34,567.89",
                "de_DE" to "$1.234.567,89",
            )

        val actual = expected.mapValues { (name, _) -> usdText(amount, region(name)) }

        assertEquals(expected, actual)
    }

    // iOS writes the same number itself. Only its digits may differ, because ours are always 0 to 9.
    @Test
    fun `F-96 amounts look as iOS writes them in every region`() {
        val names = NSLocale.availableLocaleIdentifiers.map { it.toString() }
        val different =
            names.mapNotNull { name ->
                val ours = usdText(amount, region(name)).drop(1)
                val phone = writtenByIos(NSLocale(name))
                "$name: $ours, $phone".takeIf { ours.withoutDigits() != phone.withoutDigits() }
            }

        assertTrue(names.size > 100)
        assertEquals(emptyList(), different)
    }

    private fun writtenByIos(locale: NSLocale): String {
        val formatter = NSNumberFormatter()
        formatter.locale = locale
        formatter.numberStyle = NSNumberFormatterDecimalStyle
        formatter.minimumFractionDigits = 2u
        return assertNotNull(formatter.stringFromNumber(NSNumber(1_234_567.89)))
    }

    // Some old scripts need two characters for one digit, and both of those are surrogates.
    private fun String.withoutDigits() =
        filterNot { it.isLowSurrogate() }
            .map { if (it.isDigit() || it.isHighSurrogate()) '0' else it }
            .joinToString("")

    @Test
    fun `F-96 times use the clock and the time zone of the phone`() {
        val at = Instant.parse("2026-12-31T14:32:08Z")

        val texts = listOf("en_US", "de_DE", "ja_JP").map { timeText(at, region(it)) }

        // India is 5 hours and 30 minutes ahead of UTC.
        assertEquals(listOf("8:02 PM", "20:02", "20:02"), texts)
    }

    // New York is 5 hours behind UTC in winter and 4 in summer.
    @Test
    fun `F-96 a time uses the offset of its own day`() {
        val region = region("de_DE", zone = "America/New_York")

        val winter = timeText(Instant.parse("2026-12-31T14:32:08Z"), region)
        val summer = timeText(Instant.parse("2026-07-31T14:32:08Z"), region)

        assertEquals(listOf("09:32", "10:32"), listOf(winter, summer))
    }

    // The last time in 64 bits is at 07:12:55 UTC, and India is 5:30 ahead.
    @Test
    fun `X-12 a time that iOS cannot read does not stop the app`() {
        val far = Instant.fromEpochMilliseconds(Long.MAX_VALUE)

        assertEquals("12:42", timeText(far, region("de_DE")))
    }

    private fun region(
        locale: String,
        zone: String = "Asia/Kolkata",
    ) = phoneRegion(NSLocale(locale), assertNotNull(NSTimeZone.timeZoneWithName(zone)))
}
