package io.github.vaizakhter.papertrader.fakes

import io.github.vaizakhter.papertrader.price.SocketEvent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

class SteadyPrice(
    dispatcher: CoroutineDispatcher,
) : AutoCloseable {
    val socket = FakeSocket()
    private val scope = CoroutineScope(dispatcher)

    init {
        scope.launch {
            while (true) {
                val connection = socket.nextConnection()
                launch { sendPrices(connection) }
            }
        }
    }

    override fun close() = scope.cancel()

    private suspend fun sendPrices(connection: FakeConnection) {
        connection.deliver(SocketEvent.Open)
        var tradeId = 1
        while (connection.deliver(trade(tradeId++))) delay(1.seconds)
    }

    private fun trade(id: Int) =
        """{"stream":"btcusdt@aggTrade","data":{"e":"aggTrade","s":"BTCUSDT","a":$id,""" +
            """"p":"51075.05"}}"""
}
