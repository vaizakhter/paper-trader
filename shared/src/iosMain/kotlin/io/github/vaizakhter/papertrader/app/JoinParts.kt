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
    saveBehavior: SaveBehavior = SaveBehavior.Real,
): PaperTrader {
    val time = TimeSource.Monotonic
    val ledger = SqlLedger(files, Clock.System, Dispatchers.IO)
    return PaperTrader(
        ledger =
            if (saveBehavior ==
                SaveBehavior.Real
            ) {
                ledger
            } else {
                ScenarioLedger(ledger, saveBehavior)
            },
        livePrice = LivePrice(socket, network, time, Dispatchers.Default, Random, BTC_USD),
        clock = Clock.System,
        region = phoneRegion(),
        dispatcher = Dispatchers.Default,
        pages = ledger,
        keepAwakeFor = ::keepPhoneAwakeFor,
        network = connections,
    )
}
