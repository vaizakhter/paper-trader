package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.chart.CandleSource
import io.github.vaizakhter.papertrader.chart.ChartData
import io.github.vaizakhter.papertrader.price.BTC_USD
import io.github.vaizakhter.papertrader.price.LivePrice
import io.github.vaizakhter.papertrader.price.Network
import io.github.vaizakhter.papertrader.price.Socket
import io.github.vaizakhter.papertrader.storage.DatabaseFiles
import io.github.vaizakhter.papertrader.storage.SqlLedger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.time.TimeSource

internal fun joinParts(
    files: DatabaseFiles,
    socket: Socket,
    network: Network,
    candles: CandleSource,
    connections: AutoCloseable,
): PaperTrader {
    val time = TimeSource.Monotonic
    val ledger = SqlLedger(files, Clock.System, Dispatchers.IO)
    val livePrice = LivePrice(socket, network, time, Dispatchers.Default, Random, BTC_USD)
    return PaperTrader(
        ledger = ledger,
        livePrice = livePrice,
        chart =
            ChartData(
                source = candles,
                store = LedgerCandles(ledger),
                price = livePrice,
                network = network,
                dispatcher = Dispatchers.Default,
                clock = Clock.System,
                random = Random,
                symbol = BTC_USD,
            ),
        clock = Clock.System,
        region = phoneRegion(),
        dispatcher = Dispatchers.Default,
        keepAwakeFor = ::keepPhoneAwakeFor,
        network = connections,
    )
}
