package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.chart.CandleReply
import io.github.vaizakhter.papertrader.chart.CandleSource
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.price.Network
import io.github.vaizakhter.papertrader.price.Socket
import io.github.vaizakhter.papertrader.price.SocketEvent
import io.github.vaizakhter.papertrader.storage.IosDatabaseFiles
import io.github.vaizakhter.papertrader.storage.SqlLedger
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import platform.Foundation.NSFileManager
import platform.Foundation.NSHomeDirectory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalForeignApi::class)
class LeavingTheAppTest {
    private val folder = NSHomeDirectory() + "/Library/Application Support/leaving"
    private val files = IosDatabaseFiles("test.sqlite", folder)
    private val events = Channel<SocketEvent>(Channel.UNLIMITED)
    private val disconnected = MutableStateFlow(false)

    @BeforeTest
    fun makeFolder() {
        deleteFolder()
        NSFileManager.defaultManager.createDirectoryAtPath(folder, true, null, null)
    }

    @AfterTest
    fun deleteFolder() {
        NSFileManager.defaultManager.removeItemAtPath(folder, null)
    }

    // The second price comes within 5 s, so only leaving the app saves it (F-25).
    @Test
    fun `F-25 X-8 the newest price is in the file after the app left and disconnected`() =
        runBlocking {
            val app = joinParts(files, OneSocket(), AlwaysOnline, NoCandles, AutoCloseable {})
            app.enterForeground()
            withTimeout(10.seconds) {
                app.home.first { it.portfolio is Portfolio.Ready }
                events.send(SocketEvent.Open)
                for ((id, dollars) in listOf("51075.00", "51076.00").withIndex()) {
                    events.send(trade(id, dollars))
                    app.home.first { it.card.price?.contains(dollars.take(5).drop(2)) == true }
                }

                app.enterBackground()
                disconnected.first { it }
            }
            app.close().join()

            val ledger = SqlLedger(files, Clock.System, Dispatchers.IO)
            ledger.open()
            val saved = ledger.wallet.value?.lastPrice
            ledger.close().join()
            assertEquals(Price(5_107_600), saved?.price)
        }

    private fun trade(
        id: Int,
        dollars: String,
    ) = SocketEvent.Text(
        """{"stream":"btcusdt@aggTrade","data":{"e":"aggTrade","s":"BTCUSDT",""" +
            """"a":$id,"p":"$dollars"}}""",
    )

    private object AlwaysOnline : Network {
        override val online = MutableStateFlow(true)
    }

    private inner class OneSocket : Socket {
        override fun connect(
            address: String,
            send: Flow<String>,
        ): Flow<SocketEvent> =
            flow {
                try {
                    for (event in events) emit(event)
                } finally {
                    disconnected.value = true
                }
            }
    }
}

private object NoCandles : CandleSource {
    override suspend fun get(address: String): CandleReply = CandleReply.Failed
}
