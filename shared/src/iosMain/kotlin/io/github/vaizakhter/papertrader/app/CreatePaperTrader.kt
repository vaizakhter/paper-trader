package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.chart.BinanceCandleSource
import io.github.vaizakhter.papertrader.chart.CandleSource
import io.github.vaizakhter.papertrader.price.BinanceSocket
import io.github.vaizakhter.papertrader.price.Network
import io.github.vaizakhter.papertrader.price.PhoneNetwork
import io.github.vaizakhter.papertrader.price.Socket
import io.github.vaizakhter.papertrader.price.createBinanceClient
import io.github.vaizakhter.papertrader.storage.IosDatabaseFiles
import kotlin.experimental.ExperimentalObjCRefinement
import kotlin.native.HiddenFromObjC

fun createPaperTrader(): PaperTrader {
    val client = createBinanceClient()
    val network = PhoneNetwork()
    val connections =
        AutoCloseable {
            network.close()
            client.close()
        }
    return joinParts(
        IosDatabaseFiles(),
        BinanceSocket(client),
        network,
        BinanceCandleSource(client),
        connections,
    )
}

@OptIn(ExperimentalObjCRefinement::class)
@HiddenFromObjC
fun createPaperTrader(
    databaseFolder: String,
    databaseName: String,
    socket: Socket,
    network: Network,
    candles: CandleSource,
    connections: AutoCloseable,
): PaperTrader =
    joinParts(
        IosDatabaseFiles(databaseName, databaseFolder),
        socket,
        network,
        candles,
        connections,
    )
