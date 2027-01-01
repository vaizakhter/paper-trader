package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.money.SpokenUsd
import io.github.vaizakhter.papertrader.money.spokenBtc
import io.github.vaizakhter.papertrader.money.spokenUsd
import io.github.vaizakhter.papertrader.price.PriceStatus

data class HomeState(
    val portfolio: Portfolio,
    val card: PriceCard,
    val startingBalance: String,
)

sealed interface Portfolio {
    data object Loading : Portfolio

    data class Ready(
        val total: String,
        val isTotalQuiet: Boolean,
        val line: PortfolioLine,
        val usd: String,
        val btc: String,
    ) : Portfolio {
        val spokenTotal: SpokenUsd get() = spokenUsd(total)
        val spokenUsd: SpokenUsd get() = spokenUsd(usd)
        val spokenBtc: String get() = spokenBtc(btc)
    }

    data class Failed(
        val problem: DataProblem,
    ) : Portfolio
}

sealed interface PortfolioLine {
    data class Up(
        val amount: String,
    ) : PortfolioLine {
        val spoken: SpokenUsd get() = spokenUsd(amount)
    }

    data class Down(
        val amount: String,
    ) : PortfolioLine {
        val spoken: SpokenUsd get() = spokenUsd(amount)
    }

    data class Same(
        val amount: String,
    ) : PortfolioLine {
        val spoken: SpokenUsd get() = spokenUsd(amount)
    }

    data class AsOf(
        val time: String,
    ) : PortfolioLine
}

data class PriceCard(
    val price: String?,
    val direction: PriceDirection?,
    val status: PriceStatus,
    val retryTime: String?,
) {
    val spokenDollars: String? get() = price?.let { spokenUsd(it).dollars }
}

enum class PriceDirection { Up, Down }
