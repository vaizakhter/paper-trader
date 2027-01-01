package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.money.Region
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSISO8601DateFormatter
import platform.Foundation.NSLocale
import platform.Foundation.NSNumberFormatter
import platform.Foundation.NSNumberFormatterDecimalStyle
import platform.Foundation.NSTimeZone
import platform.Foundation.currentLocale
import platform.Foundation.localTimeZone
import platform.Foundation.resetSystemTimeZone
import platform.Foundation.secondsFromGMT
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

internal fun PaperTrader.readRegion() {
    // Without this, iOS keeps giving the time zone from when the app started.
    NSTimeZone.resetSystemTimeZone()
    changeRegion(phoneRegion())
}

internal fun phoneRegion(
    locale: NSLocale = NSLocale.currentLocale,
    zone: NSTimeZone = NSTimeZone.localTimeZone,
): Region {
    val numbers = NSNumberFormatter()
    numbers.locale = locale
    numbers.numberStyle = NSNumberFormatterDecimalStyle
    // iOS gives 0 for a region that writes numbers without groups.
    val lastGroup = numbers.groupingSize.toInt().takeIf { it > 0 } ?: Int.MAX_VALUE
    // iOS gives 0 when all groups have the same size.
    val otherGroups = numbers.secondaryGroupingSize.toInt().takeIf { it > 0 } ?: lastGroup
    // "j" stands for the hour as the phone shows it, and H and k are the hours of a 24-hour clock.
    val hour = NSDateFormatter.dateFormatFromTemplate("j", 0u, locale).orEmpty()
    return Region(
        decimalPoint = numbers.decimalSeparator.first(),
        thousands = numbers.groupingSeparator.first(),
        lastGroup = lastGroup,
        otherGroups = otherGroups,
        clock24 = 'H' in hour || 'k' in hour,
        offsetAt = {
            // The other ways to an NSDate need a floating point number (F-13).
            val second = Instant.fromEpochSeconds(it.epochSeconds)
            val date = NSISO8601DateFormatter().dateFromString("$second")
            // A damaged file can have a time in a year that iOS cannot read.
            val offset = date?.let(zone::secondsFromGMTForDate) ?: zone.secondsFromGMT
            offset.seconds
        },
    )
}
