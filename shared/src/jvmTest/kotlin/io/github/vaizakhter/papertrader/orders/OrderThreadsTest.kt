package io.github.vaizakhter.papertrader.orders

import io.github.vaizakhter.papertrader.money.Side
import io.github.vaizakhter.papertrader.storage.OpenResult
import io.github.vaizakhter.papertrader.storage.SavedDataTest
import io.github.vaizakhter.papertrader.storage.Trader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

internal class OrderThreadsTest : SavedDataTest() {
    private val rounds = 800

    // A lock that wakes the threads one after another would leave no overlap.
    private suspend fun atTheSameMoment(vararg actions: () -> Unit) =
        coroutineScope {
            val waiting = AtomicInteger(actions.size)
            for (action in actions) {
                launch(Dispatchers.IO) {
                    waiting.decrementAndGet()
                    while (waiting.get() > 0) Thread.onSpinWait()
                    action()
                }
            }
        }

    @Test
    fun `X-13 Confirm from several threads while prices arrive gives one order`() =
        runBlocking(Dispatchers.Default) {
            withTimeout(25.seconds) {
                val ledger = WatchedLedger(Trader(newPhone()).ledger)
                assertEquals(OpenResult.Ready, ledger.open())
                val feed = PriceFeed(TimeSource.Monotonic, Dispatchers.Default)
                feed.livePrice.enterForeground()
                while (!feed.isOpen) yield()
                val keys = AtomicInteger()
                val app = CoroutineScope(Dispatchers.Default + Job())
                val engine =
                    OrderEngine(
                        feed.livePrice,
                        ledger,
                        { "key-${keys.incrementAndGet()}" },
                        app,
                        stopsOnWrongBalance = true,
                    )
                // $5.11 each, so that the money is enough for every round.
                val small = btcInput(Side.Buy, 10_000)
                val market = market(PRICE, usd = 1_000_000)

                repeat(rounds) { round ->
                    feed.send(PRICE)
                    while (feed.livePrice.takePrice() == null) yield()
                    engine.handle(TicketEvent.InputValid(small, market))
                    engine.review()
                    atTheSameMoment(
                        { engine.confirm() },
                        { engine.confirm() },
                        { engine.confirm() },
                        { repeat(20) { engine.handle(TicketEvent.PriceFresh(market)) } },
                    )
                    val result =
                        engine.state.first {
                            it !is OrderState.Confirming &&
                                it !is OrderState.Submitting
                        }

                    assertIs<OrderState.Filled>(result, "Round $round")
                    assertEquals(round + 1, ledger.sent.size, "Round $round")
                    engine.handle(TicketEvent.Dismiss(keepsAmount = false, market = null))
                }

                assertEquals(rounds, ledger.sent.toSet().size)
                // 0.0001 BTC costs $5.11 at $51,075.05, rounded up (F-15).
                assertEquals(
                    1_000_000L - rounds * 511,
                    ledger.wallet.value
                        ?.usd
                        ?.value,
                )
                app.cancel()
                feed.livePrice.enterBackground()
            }
        }
}
