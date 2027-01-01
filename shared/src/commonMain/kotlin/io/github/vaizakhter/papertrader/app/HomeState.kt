package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.price.PriceStatus

data class HomeState(
    val portfolio: Portfolio,
    val card: PriceCard,
)

sealed interface Portfolio {
    data object Loading : Portfolio

    data class Ready(
        val total: String,
        val isTotalQuiet: Boolean,
        val line: PortfolioLine,
        val usd: String,
        val btc: String,
    ) : Portfolio

    data class Failed(
        val problem: DataProblem,
    ) : Portfolio
}

sealed interface PortfolioLine {
    data class Up(
        val amount: String,
    ) : PortfolioLine

    data class Down(
        val amount: String,
    ) : PortfolioLine

    data class Same(
        val amount: String,
    ) : PortfolioLine

    data class AsOf(
        val time: String,
    ) : PortfolioLine
}

data class PriceCard(
    val price: String?,
    val direction: PriceDirection?,
    val status: PriceStatus,
    val retryTime: String?,
)

enum class PriceDirection { Up, Down }
