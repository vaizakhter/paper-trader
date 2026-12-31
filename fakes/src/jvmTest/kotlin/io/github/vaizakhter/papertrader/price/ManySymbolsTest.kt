package io.github.vaizakhter.papertrader.price

import io.github.vaizakhter.papertrader.fakes.FakeNetwork
import io.github.vaizakhter.papertrader.fakes.FakeSocket
import io.github.vaizakhter.papertrader.money.Price
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TestTimeSource

private const val SYMBOLS = 10_000

class ManySymbolsTest {
    private val updates = if (System.getenv("LONG_TESTS") == "true") 20_000_000 else 2_000_000

    private fun usedMemory(): Long {
        repeat(3) { System.gc() }
        return Runtime.getRuntime().run { totalMemory() - freeMemory() }
    }

    private fun cents(
        symbol: Int,
        round: Int,
    ) = 1_000_000L + symbol * 100 + round % 100

    // Kept in a list, even 8 bytes for each update would be 16 MB. The time stands still, so a
    // slow computer cannot make a price 10 s old.
    @Test
    fun `LT-7 millions of updates across 10000 symbols leave the memory flat`() =
        runBlocking(Dispatchers.Default) {
            withTimeout(10.minutes) {
                val time = TestTimeSource()
                val network = FakeNetwork()
                val prices =
                    List(SYMBOLS) {
                        val socket = FakeSocket()
                        val symbol = "coin$it"
                        val price =
                            LivePrice(
                                socket,
                                network,
                                time,
                                Dispatchers.Default,
                                Random(it),
                                symbol,
                            )
                        price.enterForeground()
                        val connection = socket.nextConnection()
                        connection.deliver(SocketEvent.Open)
                        price to connection
                    }

                suspend fun deliverRounds(rounds: IntRange) =
                    coroutineScope {
                        for (group in prices.indices.chunked(SYMBOLS / 8)) {
                            launch {
                                for (round in rounds) {
                                    for (symbol in group) {
                                        val text = trade(cents(symbol, round), round.toLong())
                                        prices[symbol].second.deliver(
                                            text.replace("btcusdt", "coin$symbol"),
                                        )
                                    }
                                }
                            }
                        }
                    }

                deliverRounds(1..10)
                val before = usedMemory()
                val last = 10 + updates / SYMBOLS

                deliverRounds(11..last)

                val grown = usedMemory() - before
                assertTrue(grown < 8_000_000, "$grown bytes more")
                for ((symbol, price) in prices.withIndex()) {
                    assertEquals(Price(cents(symbol, last)), price.first.takePrice())
                    price.first.enterBackground()
                }
            }
        }
}
