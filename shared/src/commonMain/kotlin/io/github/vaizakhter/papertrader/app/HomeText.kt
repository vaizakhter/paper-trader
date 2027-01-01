package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.money.Amount
import io.github.vaizakhter.papertrader.money.Cents
import io.github.vaizakhter.papertrader.money.DOLLAR_SIGN
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Quote
import io.github.vaizakhter.papertrader.money.Region
import io.github.vaizakhter.papertrader.money.Side
import io.github.vaizakhter.papertrader.money.btcText
import io.github.vaizakhter.papertrader.money.quote
import io.github.vaizakhter.papertrader.money.spokenUsd
import io.github.vaizakhter.papertrader.money.timeText
import io.github.vaizakhter.papertrader.money.usdText
import io.github.vaizakhter.papertrader.storage.LastPrice
import io.github.vaizakhter.papertrader.storage.STARTING_BALANCES
import io.github.vaizakhter.papertrader.storage.Wallet
import kotlin.math.abs

internal fun startingBalanceText(region: Region): String =
    DOLLAR_SIGN + spokenUsd(usdText(STARTING_BALANCES.usd, region)).dollars

internal fun readyPortfolio(
    state: PortfolioState,
    wallet: Wallet,
    known: LastPrice?,
    price: Price?,
    region: Region,
): Portfolio {
    val btcWorth = worth(wallet, price) ?: return Portfolio.Loading
    val total = wallet.usd.value + btcWorth
    // With 0 BTC the total needs no price, so its age says nothing.
    val asOf = known?.at?.takeIf { state == PortfolioState.AsOf && wallet.btc.value > 0 }
    val line =
        if (asOf != null) {
            PortfolioLine.AsOf(timeText(asOf, region))
        } else {
            sinceStart(total - STARTING_BALANCES.usd.value, region)
        }
    return Portfolio.Ready(
        total = usdText(Cents(total), region),
        isTotalQuiet = asOf != null,
        line = line,
        usd = usdText(wallet.usd, region),
        btc = btcText(wallet.btc, region),
    )
}

// Selling rounds the dollars down, as F-74 asks. null means there is no right amount to show.
private fun worth(
    wallet: Wallet,
    price: Price?,
): Long? {
    if (wallet.btc.value == 0L) return 0
    if (price == null) return null
    return when (val sale = quote(Side.Sell, Amount.Btc(wallet.btc), price)) {
        is Quote.Ok -> sale.usd.value
        Quote.TooSmall -> 0
        Quote.Overflow -> null
    }
}

private fun sinceStart(
    change: Long,
    region: Region,
): PortfolioLine {
    val amount = usdText(Cents(abs(change)), region)
    return when {
        change > 0 -> PortfolioLine.Up(amount)
        change < 0 -> PortfolioLine.Down(amount)
        else -> PortfolioLine.Same(amount)
    }
}
