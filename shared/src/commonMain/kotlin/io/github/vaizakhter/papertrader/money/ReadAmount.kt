package io.github.vaizakhter.papertrader.money

fun readTyped(
    text: String,
    unit: AmountUnit,
    region: Region,
): Amount? {
    val whole = text.substringBefore(region.decimalPoint)
    val fraction = text.substringAfter(region.decimalPoint, missingDelimiterValue = "")
    if (fraction.length > unit.decimals) return null
    val digits = oneAlphabetDigits(whole + fraction) ?: return null
    val value = digits + "0".repeat(unit.decimals - fraction.length)
    return value.toLongOrNull()?.let { amount(it, unit) }
}

fun readPasted(
    text: String,
    unit: AmountUnit,
    region: Region,
): Amount? {
    val number =
        when (unit) {
            AmountUnit.Usd -> text.trim().removePrefix(DOLLAR_SIGN)
            AmountUnit.Btc -> text.trim().removeSuffix(BTC_ENDING)
        }
    val whole = number.substringBefore(region.decimalPoint)
    val digits = whole.replace(region.thousands.toString(), "")
    if (whole != digits && whole != inGroups(withoutZerosInFront(digits), region)) return null
    return readTyped(digits + number.removePrefix(whole), unit, region)
}

private fun oneAlphabetDigits(text: String): String? {
    val digits = text.map { it.digitToIntOrNull() ?: return null }
    val zeros = digits.mapIndexed { index, digit -> text[index] - digit }
    return if (zeros.distinct().size == 1) digits.joinToString("") else null
}

private fun withoutZerosInFront(digits: String): String =
    digits.trimStart { it.digitToIntOrNull() == 0 }

private fun amount(
    value: Long,
    unit: AmountUnit,
): Amount =
    when (unit) {
        AmountUnit.Usd -> Amount.Usd(Cents(value))
        AmountUnit.Btc -> Amount.Btc(Satoshis(value))
    }
