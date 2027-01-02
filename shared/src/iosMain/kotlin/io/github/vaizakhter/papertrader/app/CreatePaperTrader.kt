package io.github.vaizakhter.papertrader.app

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
    return joinParts(IosDatabaseFiles(), BinanceSocket(client), network, connections)
}

@OptIn(ExperimentalObjCRefinement::class)
@HiddenFromObjC
fun createPaperTrader(
    databaseFolder: String,
    databaseName: String,
    socket: Socket,
    network: Network,
    connections: AutoCloseable,
    slowSaveMillis: Long = 0,
    saveFault: SaveFault = SaveFault.None,
): PaperTrader =
    joinParts(
        IosDatabaseFiles(databaseName, databaseFolder),
        socket,
        network,
        connections,
        slowSaveMillis,
        saveFault,
    )
