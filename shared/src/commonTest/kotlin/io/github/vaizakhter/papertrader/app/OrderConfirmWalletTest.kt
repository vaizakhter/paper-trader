package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Side
import io.github.vaizakhter.papertrader.storage.Ledger
import io.github.vaizakhter.papertrader.storage.OrderRequest
import io.github.vaizakhter.papertrader.storage.SaveResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

private class GatedLedger(
    private val inner: FakeLedger,
    private val gate: CompletableDeferred<Unit>,
) : Ledger by inner {
    override suspend fun save(
        order: OrderRequest,
        price: Price?,
    ): SaveResult {
        val result = inner.save(order, price)
        gate.await()
        return result
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class OrderConfirmWalletTest {
    // $500.00 at $51,075.05 buys 0.00978951 BTC (B-4), leaving $9,500.00.
    @Test
    fun `F-28 F-19 a wallet change while placing keeps the Confirm balances after`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val clock =
                object : Clock {
                    override fun now(): Instant = STEP_START
                }
            val base = FakeLedger(1_000_000, 0, clock)
            val gate = CompletableDeferred<Unit>()
            val ledger = GatedLedger(base, gate)
            val feed = StepPriceFeed(testScheduler.timeSource, dispatcher)
            val app = PaperTrader(ledger, feed.livePrice, clock, STEP_REGION, dispatcher) {}
            try {
                app.enterForeground()
                var tries = 0
                while (!feed.isOpen && tries < 400) {
                    runCurrent()
                    advanceTimeBy(100.milliseconds)
                    tries++
                }
                assertTrue(feed.isOpen)
                feed.send(STEP_PRICE)
                advanceTimeBy(300.milliseconds)
                runCurrent()

                app.openTicket(Side.Buy)
                runCurrent()
                app.typeAmount("500")
                runCurrent()
                app.review()
                runCurrent()
                app.confirm()
                runCurrent()

                val placing = assertIs<OrderStep.Confirm>(app.order.value)
                assertTrue(placing.isPlacing)
                assertEquals(TicketNumber.Exact("$9,500.00"), placing.usdAfter)
                assertEquals(TicketNumber.About("0.00978951 BTC"), placing.btcAfter)

                gate.complete(Unit)
                runCurrent()
                val filled = assertIs<OrderStep.Filled>(app.order.value)
                assertEquals("$9,500.00", filled.usd)
                assertEquals("0.00978951 BTC", filled.btc)
            } finally {
                gate.complete(Unit)
                app.close()
                runCurrent()
            }
        }
}
