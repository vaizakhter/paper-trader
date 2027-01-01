package io.github.vaizakhter.papertrader.orders

import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Side
import io.github.vaizakhter.papertrader.orders.OrderState.Confirming
import io.github.vaizakhter.papertrader.orders.OrderState.Filled
import io.github.vaizakhter.papertrader.orders.OrderState.Ready
import io.github.vaizakhter.papertrader.orders.OrderState.Rejected
import io.github.vaizakhter.papertrader.orders.OrderState.Submitting
import io.github.vaizakhter.papertrader.storage.Reason
import io.github.vaizakhter.papertrader.storage.SavedDataTest
import io.github.vaizakhter.papertrader.storage.Wallet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

internal class OrderEngineTest : SavedDataTest() {
    private val setup by lazy { OrderSetup(newPhone()) }

    private fun balances() = setup.wallet.usd.value to setup.wallet.btc.value

    private fun rejected(reason: Reason) = Rejected(buy500.withKey("key-1"), reason)

    @Test
    fun `B-4 a buy takes USD and adds BTC at the live price`() =
        with(setup) {
            openPopup()

            confirm()

            val row = rows.single()
            assertIs<Filled>(state)
            assertEquals(listOf("key-1", "filled", "buy"), listOf(row.id, row.status, row.side))
            assertEquals(PRICE, row.price)
            assertEquals(950_000L to 978_951L, balances())
        }

    @Test
    fun `B-5 a sale takes BTC and adds USD at the live price`() =
        with(setup) {
            openPopup()
            confirm()
            engine.handle(TicketEvent.Dismiss(keepsAmount = false, market = null))

            openPopup(btcInput(Side.Sell, 500_000))
            confirm()

            // $9,500.00 + $255.37 and 978,951 - 500,000 satoshis.
            assertIs<Filled>(state)
            assertEquals(975_537L to 478_951L, balances())
        }

    @Test
    fun `M-9 the order fills at the price of Confirm, not of the popup`() =
        with(setup) {
            openPopup(cents = 5_100_000)
            price(5_090_000)
            price(PRICE)

            confirm()

            assertEquals(PRICE, rows.single().price)
            assertEquals(978_951, wallet.btc.value)
        }

    @Test
    fun `M-9 a price after Confirm does not change the order`() =
        with(setup) {
            ledger.beforeSave = { delay(2.seconds) }
            openPopup()
            confirm()

            for (cents in listOf(6_000_000L, 4_000_000L)) {
                price(cents)
                engine.handle(TicketEvent.PriceFresh(market(cents)))
                assertEquals(Submitting(buy500.withKey("key-1"), Price(PRICE)), state)
            }
            pass(2.seconds)

            assertEquals(PRICE, rows.single().price)
        }

    @Test
    fun `M-9 the order trades at the price it shows, also when the next price follows at once`() =
        with(setup) {
            openPopup()
            val screen = CoroutineScope(Dispatchers.Unconfined)
            screen.launch {
                engine.state.collect { if (it is Submitting) feed.send(PRICE + 1) }
            }
            ledger.beforeSave = { delay(1.seconds) }

            confirm()
            val shown = assertIs<Submitting>(state).price
            pass(1.seconds)
            screen.cancel()

            assertEquals(Price(PRICE + 1), feed.livePrice.shown.value.lastPrice)
            assertEquals(Price(PRICE), shown)
            assertEquals(PRICE, rows.single().price)
        }

    @Test
    fun `F-67 a tap on Confirm never confirms the next popup`() =
        with(setup) {
            openPopup()

            engine.confirm()
            engine.handle(TicketEvent.Cancel)
            engine.review()
            time.runCurrent()

            assertEquals(Confirming(buy500.withKey("key-2")), state)
            assertEquals(emptyList(), ledger.sent)
        }

    @Test
    fun `L-3 the order keeps that there was no live price at Confirm`() =
        with(setup) {
            ledger.beforeSave = { delay(1.seconds) }
            openPopup()
            feed.livePrice.enterBackground()
            confirm()

            feed.livePrice.enterForeground()
            time.runCurrent()
            price(PRICE)

            assertEquals(Submitting(buy500.withKey("key-1"), price = null), state)
            pass(1.seconds)
            assertEquals(rejected(Reason.PriceLost), state)
        }

    @Test
    fun `F-18 balance and minimum are checked again at Confirm`() {
        val cases =
            listOf(
                // 0.19 BTC costs $9,704.26 at $51,075.05 and $10,070.00 at $53,000.00.
                Triple(btcInput(Side.Buy, 19_000_000), 5_300_000L, Reason.PriceMoved),
                // 0.0001 BTC costs $5.11 at $51,075.05 and $4.90 at $49,000.00.
                Triple(btcInput(Side.Buy, 10_000), 4_900_000L, Reason.UnderMinimum),
            )
        for ((asked, later, reason) in cases) {
            with(OrderSetup(newPhone())) {
                openPopup(asked)
                price(later)

                confirm()

                assertEquals(Rejected(asked.withKey("key-1"), reason), state)
                assertEquals(newUser, wallet)
                assertEquals("not_filled", rows.single().status)
            }
        }
    }

    @Test
    fun `L-3 no trade without a live price at Confirm`() {
        val losses =
            mapOf<String, OrderSetup.() -> Unit>(
                "closed" to { feed.drop() },
                "background" to { feed.livePrice.enterBackground() },
                "10 s old" to { pass(10.seconds) },
            )
        for ((name, lose) in losses) {
            with(OrderSetup(newPhone())) {
                openPopup()
                lose()
                time.runCurrent()

                confirm()

                assertEquals(rejected(Reason.PriceLost), state, name)
                assertEquals(newUser, wallet, name)
                assertEquals(listOf("price_lost"), rows.map { it.reason }, name)
            }
        }
    }

    @Test
    fun `L-3 a price of 9_999 s still trades`() =
        with(setup) {
            openPopup()
            pass(9_999.milliseconds)

            confirm()

            assertIs<Filled>(state)
            assertEquals(PRICE, rows.single().price)
        }

    @Test
    fun `2_3 a connection lost just after Confirm does not stop the trade`() =
        with(setup) {
            ledger.beforeSave = { delay(1.seconds) }
            openPopup()
            confirm()

            feed.drop()
            engine.handle(TicketEvent.PriceStale)
            pass(1.seconds)

            assertIs<Filled>(state)
            assertEquals(PRICE, rows.single().price)
        }

    @Test
    fun `T-9 B-6 a trade makes no request`() =
        with(setup) {
            openPopup()
            val before = feed.requests.get()
            assertTrue(before > 0)

            confirm()

            assertIs<Filled>(state)
            assertEquals(before, feed.requests.get())
        }

    @Test
    fun `X-13 two fast taps give one order`() =
        with(setup) {
            openPopup()

            engine.confirm()
            engine.confirm()
            time.runCurrent()
            confirm()

            assertEquals(listOf("key-1"), rows.map { it.id })
            assertEquals(listOf("key-1"), ledger.sent)
            assertEquals(950_000L to 978_951L, balances())
        }

    @Test
    fun `F-59 F-60 Confirm returns at once, and the result comes when the save ends`() {
        for (length in listOf(0, 4, 4_000, 5_000).map { it.milliseconds }) {
            with(OrderSetup(newPhone())) {
                ledger.beforeSave = { delay(length) }
                openPopup()

                engine.confirm()
                assertEquals(emptyList(), rows)
                if (length.isPositive()) {
                    pass(length - 1.milliseconds)
                    assertIs<Submitting>(state, "$length")
                    pass(1.milliseconds)
                }
                time.runCurrent()
                assertIs<Filled>(state, "$length")
            }
        }
    }

    @Test
    fun `F-61 closing the sheet and leaving the app neither stop nor repeat an order`() =
        with(setup) {
            ledger.beforeSave = { delay(3.seconds) }
            openPopup()
            confirm()

            engine.handle(TicketEvent.InputCleared)
            engine.handle(TicketEvent.Dismiss(keepsAmount = false, market = null))
            feed.livePrice.enterBackground()
            pass(1.seconds)
            engine.handle(TicketEvent.InputValid(buy500, market(PRICE)))
            engine.review()
            confirm()
            assertEquals(Submitting(buy500.withKey("key-1"), Price(PRICE)), state)
            pass(2.seconds)
            feed.livePrice.enterForeground()
            pass(5.seconds)

            assertEquals("key-1", assertIs<Filled>(state).order.id)
            assertEquals(listOf("key-1"), rows.map { it.id })
            assertEquals(listOf("key-1"), ledger.sent)
        }

    @Test
    fun `F-61 a result that was not seen stays`() =
        with(setup) {
            openPopup()
            confirm()
            val filled = state

            engine.handle(TicketEvent.InputCleared)
            engine.handle(TicketEvent.InputValid(buy500, market(PRICE)))
            engine.review()
            confirm()

            assertEquals(filled, state)
            assertEquals(1, rows.size)
        }

    @Test
    fun `F-67 Cancel throws the key away`() =
        with(setup) {
            openPopup()
            assertEquals(Confirming(buy500.withKey("key-1")), state)
            engine.handle(TicketEvent.Cancel)
            assertEquals(Ready(buy500), state)

            engine.review()
            assertEquals(Confirming(buy500.withKey("key-2")), state)
            confirm()

            assertEquals(listOf("key-2"), rows.map { it.id })
        }

    @Test
    fun `F-23 F-76 both balances and the total change in one moment, after the save`() =
        with(setup) {
            val seen = mutableListOf<Wallet?>()
            val walletOfState = mutableListOf<Pair<String, Long>>()
            val screen = CoroutineScope(Dispatchers.Unconfined)
            screen.launch { ledger.wallet.collect { seen += it } }
            screen.launch {
                engine.state.collect { walletOfState += nameOf(it) to wallet.usd.value }
            }
            ledger.beforeSave = { delay(1.seconds) }
            openPopup()

            confirm()
            pass(999.milliseconds)
            assertEquals(listOf<Wallet?>(newUser), seen)
            pass(1.milliseconds)
            screen.cancel()

            // The total is sums of this one value: USD, BTC and the price of the trade.
            assertEquals(2, seen.size)
            assertEquals(950_000L to 978_951L, balances())
            assertEquals(PRICE, wallet.lastPrice?.price?.cents)
            assertEquals(
                listOf("Submitting" to 1_000_000L, "Filled" to 950_000L),
                walletOfState.takeLast(2),
            )
        }

    @Test
    fun `N-2 N-8 200 trades under 1,000 prices a second have the newest price in time`() =
        with(setup) {
            ledger.beforeSave = { delay(4.milliseconds) }
            var cents = PRICE
            val times =
                List(200) { round ->
                    openPopup(cents = ++cents)
                    repeat(40) {
                        feed.send(++cents)
                        pass(1.milliseconds)
                    }
                    val tapped = now
                    confirm()
                    val atConfirm = cents
                    while (state is Submitting) {
                        feed.send(++cents)
                        pass(1.milliseconds)
                    }
                    assertEquals(atConfirm, rows.last().price, "Round $round")
                    engine.handle(TicketEvent.Dismiss(keepsAmount = false, market = null))
                    if (wallet.usd.value < 100_000) sellHalf(++cents)
                    now - tapped
                }

            assertTrue(times.sorted()[189] <= 100.milliseconds, "$times")
        }

    private fun OrderSetup.sellHalf(cents: Long) {
        openPopup(btcInput(Side.Sell, wallet.btc.value / 2), cents)
        confirm()
        pass(4.milliseconds)
        assertIs<Filled>(state)
        engine.handle(TicketEvent.Dismiss(keepsAmount = false, market = null))
    }
}
