package io.github.vaizakhter.papertrader.orders

import io.github.vaizakhter.papertrader.money.Cents
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Satoshis
import io.github.vaizakhter.papertrader.money.Side
import io.github.vaizakhter.papertrader.storage.Ledger
import io.github.vaizakhter.papertrader.storage.OrderRequest
import io.github.vaizakhter.papertrader.storage.Outcome
import io.github.vaizakhter.papertrader.storage.Reason
import io.github.vaizakhter.papertrader.storage.SaveResult
import io.github.vaizakhter.papertrader.storage.SavedDataTest
import io.github.vaizakhter.papertrader.storage.SavedOrder
import io.github.vaizakhter.papertrader.storage.Trader
import io.github.vaizakhter.papertrader.storage.Wallet
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

/** V-9. Each wrong ledger starts at $10,000.00 and 1 BTC. */
internal class WrongBalanceTest : SavedDataTest() {
    private class Saved(
        val side: Side,
        val usd: Long,
        val btc: Long,
        val usdAfter: Long,
        val btcAfter: Long,
        val walletUsd: Long = usdAfter,
        val walletBtc: Long = btcAfter,
    )

    private inner class WrongLedger(
        private val saved: Saved?,
    ) : Ledger by Trader(newPhone()).ledger {
        override val wallet =
            MutableStateFlow<Wallet?>(Wallet(Cents(1_000_000), Satoshis(100_000_000), null))

        override suspend fun save(
            order: OrderRequest,
            price: Price?,
        ): SaveResult {
            if (saved == null) {
                wallet.value = Wallet(Cents(999_999), Satoshis(100_000_000), null)
                return SaveResult.NotFilled(Reason.PriceMoved)
            }
            wallet.value = Wallet(Cents(saved.walletUsd), Satoshis(saved.walletBtc), null)
            val outcome =
                Outcome.Filled(
                    Cents(saved.usd),
                    Satoshis(saved.btc),
                    Price(PRICE),
                    Cents(saved.usdAfter),
                    Satoshis(saved.btcAfter),
                )
            val at = Instant.fromEpochSeconds(0)
            return SaveResult.Filled(SavedOrder(1, order.id, saved.side, order.amount, at, outcome))
        }
    }

    private fun stops(
        saved: Saved?,
        stopsOnWrongBalance: Boolean = true,
    ): Boolean {
        val time = TestCoroutineScheduler()
        val dispatcher = StandardTestDispatcher(time)
        val feed = PriceFeed(time.timeSource, dispatcher)
        feed.livePrice.enterForeground()
        time.runCurrent()
        feed.send(PRICE)
        time.runCurrent()
        var stopped = false
        val app =
            CoroutineScope(
                dispatcher + Job() +
                    CoroutineExceptionHandler {
                        _,
                        _,
                        ->
                        stopped = true
                    },
            )
        val engine =
            OrderEngine(feed.livePrice, WrongLedger(saved), { "key-1" }, app, stopsOnWrongBalance)
        val asked = buy500.copy(side = saved?.side ?: Side.Buy)
        val market = market(PRICE, usd = 1_000_000, btc = 100_000_000)
        engine.handle(TicketEvent.InputValid(asked, market))
        engine.review()

        engine.confirm()
        time.runCurrent()

        return stopped
    }

    // $500.00 and 978,951 or 978,952 satoshis: B-4, and F-15 for the sale.
    private val rightBuy = Saved(Side.Buy, 50_000, 978_951, 950_000, 100_978_951)
    private val rightSale = Saved(Side.Sell, 50_000, 978_952, 1_050_000, 99_021_048)

    private val wrong =
        mapOf(
            "USD after the trade" to Saved(Side.Buy, 50_000, 978_951, 950_001, 100_978_951),
            "BTC after the trade" to Saved(Side.Sell, 50_000, 978_952, 1_050_000, 99_021_047),
            "USD in the wallet" to
                Saved(Side.Buy, 50_000, 978_951, 950_000, 100_978_951, walletUsd = 949_999),
            "BTC in the wallet" to
                Saved(Side.Buy, 50_000, 978_951, 950_000, 100_978_951, walletBtc = 100_978_950),
            "USD below zero" to Saved(Side.Buy, 1_000_001, 19_579_051, -1, 119_579_051),
            "BTC below zero" to Saved(Side.Sell, 5_107_506, 100_000_001, 6_107_506, -1),
            "a trade without a result" to null,
        )

    @Test
    fun `V-9 a Debug build stops when M-1 or M-2 is broken after an order`() {
        for ((name, saved) in wrong) {
            assertEquals(true, stops(saved), name)
        }
    }

    @Test
    fun `V-9 a right order does not stop the app`() {
        assertEquals(false, stops(rightBuy))
        assertEquals(false, stops(rightSale))
    }

    @Test
    fun `V-9 only Debug builds stop`() {
        for ((name, saved) in wrong) {
            assertEquals(false, stops(saved, stopsOnWrongBalance = false), name)
        }
    }
}
