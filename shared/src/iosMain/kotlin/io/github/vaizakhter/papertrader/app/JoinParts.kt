package io.github.vaizakhter.papertrader.app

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
    connections: AutoCloseable,
    slowSaveMillis: Long = 0,
    saveFault: SaveFault = SaveFault.None,
): PaperTrader {
    val time = TimeSource.Monotonic
    val sql = SqlLedger(files, Clock.System, Dispatchers.IO)
    val ledger =
        if (slowSaveMillis == 0L && saveFault == SaveFault.None) {
            sql
        } else {
            FaultyLedger(sql, slowSaveMillis, saveFault)
        }
    return PaperTrader(
        ledger = ledger,
        livePrice = LivePrice(socket, network, time, Dispatchers.Default, Random, BTC_USD),
        clock = Clock.System,
        region = phoneRegion(),
        dispatcher = Dispatchers.Default,
        keepAwakeFor = ::keepPhoneAwakeFor,
        network = connections,
    )
}
