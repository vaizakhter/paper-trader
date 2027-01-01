package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.app.PortfolioEvent.PriceFresh
import io.github.vaizakhter.papertrader.app.PortfolioEvent.PriceStale
import io.github.vaizakhter.papertrader.app.PortfolioEvent.Reopening
import io.github.vaizakhter.papertrader.app.PortfolioEvent.WalletChanged
import io.github.vaizakhter.papertrader.app.PortfolioEvent.WalletLoaded
import io.github.vaizakhter.papertrader.app.PortfolioState.AsOf
import io.github.vaizakhter.papertrader.app.PortfolioState.Live
import io.github.vaizakhter.papertrader.app.PortfolioState.Loading
import io.github.vaizakhter.papertrader.app.PortfolioState.Unpriced
import kotlin.test.Test
import kotlin.test.assertEquals

class PortfolioStateTest {
    // The table of SM-6, a column for each of the events below. `-` keeps the state.
    private val events = listOf(PriceFresh, PriceStale, WalletChanged, Reopening)
    private val table =
        mapOf(
            Loading to listOf(Loading, Loading, Loading, Loading),
            Live to listOf(Live, AsOf, Live, Loading),
            AsOf to listOf(Live, AsOf, AsOf, Loading),
            Unpriced to listOf(Live, Unpriced, Unpriced, Loading),
        )

    @Test
    fun `SM-6 each event in each state gives the state of the table`() {
        for ((state, row) in table) {
            for ((event, expected) in events.zip(row)) {
                assertEquals(expected, next(state, event), "$state, $event")
            }
        }
    }

    // "WalletLoaded" and the three rules under the table of SM-6.
    @Test
    fun `SM-6 what is known of the price picks the state of a loaded wallet`() {
        val loaded =
            mapOf(
                WalletLoaded(isPriceFresh = true, hasPrice = true) to Live,
                WalletLoaded(isPriceFresh = false, hasPrice = true) to AsOf,
                WalletLoaded(isPriceFresh = false, hasPrice = false) to Unpriced,
            )
        for ((event, expected) in loaded) {
            assertEquals(expected, next(Loading, event), "$event")
            for (state in listOf(Live, AsOf, Unpriced)) {
                assertEquals(state, next(state, event), "$state, $event")
            }
        }
    }
}
