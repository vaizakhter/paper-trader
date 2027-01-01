package io.github.vaizakhter.papertrader.app

internal enum class PortfolioState { Loading, Live, AsOf, Unpriced }

internal sealed interface PortfolioEvent {
    data class WalletLoaded(
        val isPriceFresh: Boolean,
        val hasPrice: Boolean,
    ) : PortfolioEvent

    data object PriceFresh : PortfolioEvent

    data object PriceStale : PortfolioEvent

    data object WalletChanged : PortfolioEvent

    data object Reopening : PortfolioEvent
}

internal fun next(
    state: PortfolioState,
    event: PortfolioEvent,
): PortfolioState =
    when (event) {
        is PortfolioEvent.WalletLoaded -> {
            if (state == PortfolioState.Loading) loaded(event) else state
        }

        PortfolioEvent.PriceFresh -> {
            if (state == PortfolioState.Loading) state else PortfolioState.Live
        }

        PortfolioEvent.PriceStale -> {
            if (state == PortfolioState.Live) PortfolioState.AsOf else state
        }

        PortfolioEvent.WalletChanged -> {
            state
        }

        PortfolioEvent.Reopening -> {
            PortfolioState.Loading
        }
    }

private fun loaded(event: PortfolioEvent.WalletLoaded): PortfolioState =
    when {
        event.isPriceFresh -> PortfolioState.Live
        event.hasPrice -> PortfolioState.AsOf
        else -> PortfolioState.Unpriced
    }
