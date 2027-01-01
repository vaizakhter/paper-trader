package io.github.vaizakhter.papertrader.money

internal const val DOLLAR_SIGN = "$"
internal const val BTC_ENDING = " BTC"

fun usdText(
    value: Cents,
    region: Region,
): String =
    minus(value.value) + DOLLAR_SIGN + withoutMinus(value.value, AmountUnit.Usd.decimals, region)

fun btcText(
    value: Satoshis,
    region: Region,
): String =
    minus(value.value) + withoutMinus(value.value, AmountUnit.Btc.decimals, region) + BTC_ENDING

fun priceText(
    value: Price,
    region: Region,
): String = usdText(Cents(value.cents), region)

internal fun amountText(
    amount: Amount,
    region: Region,
): String =
    when (amount) {
        is Amount.Usd -> usdText(amount.cents, region)
        is Amount.Btc -> btcText(amount.satoshis, region)
    }

data class SpokenUsd(
    val dollars: String,
    val cents: String?,
)

internal fun spokenUsd(usdText: String): SpokenUsd {
    val cents = usdText.takeLast(AmountUnit.Usd.decimals)
    return SpokenUsd(
        dollars = usdText.removePrefix(DOLLAR_SIGN).dropLast(AmountUnit.Usd.decimals + 1),
        cents = cents.takeIf { it != "00" },
    )
}

internal fun spokenBtc(btcText: String): String = btcText.removeSuffix(BTC_ENDING)

internal fun inGroups(
    digits: String,
    region: Region,
): String {
    val otherGroups =
        digits
            .dropLast(region.lastGroup)
            .reversed()
            .chunked(region.otherGroups)
            .map { it.reversed() }
            .reversed()
    val groups = otherGroups + digits.takeLast(region.lastGroup)
    return groups.joinToString(region.thousands.toString())
}

private fun minus(value: Long): String = if (value < 0) "-" else ""

private fun withoutMinus(
    value: Long,
    decimals: Int,
    region: Region,
): String {
    // The minus is taken off the text, because the lowest 64-bit number has no positive twin.
    val digits = value.toString().removePrefix("-").padStart(decimals + 1, '0')
    return inGroups(digits.dropLast(decimals), region) +
        region.decimalPoint +
        digits.takeLast(decimals)
}
