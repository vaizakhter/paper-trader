package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.chart.CandleReply
import io.github.vaizakhter.papertrader.chart.CandleSource
import io.github.vaizakhter.papertrader.chart.CandleStore
import io.github.vaizakhter.papertrader.chart.ChartData
import io.github.vaizakhter.papertrader.chart.TestStore
import io.github.vaizakhter.papertrader.chart.klinesText
import io.github.vaizakhter.papertrader.price.LivePrice
import io.github.vaizakhter.papertrader.price.Network
import kotlinx.coroutines.CoroutineDispatcher
import kotlin.random.Random
import kotlin.time.Clock

internal class GoodCandles : CandleSource {
    val addresses = mutableListOf<String>()

    override suspend fun get(address: String): CandleReply {
        addresses += address
        return CandleReply.Ok(klinesText(300))
    }
}

internal fun testChart(
    livePrice: LivePrice,
    network: Network,
    dispatcher: CoroutineDispatcher,
    clock: Clock,
    source: CandleSource = GoodCandles(),
    store: CandleStore = TestStore(),
) = ChartData(source, store, livePrice, network, dispatcher, clock, Random(1), "btcusdt")
