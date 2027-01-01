package io.github.vaizakhter.papertrader.orders

import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Side
import io.github.vaizakhter.papertrader.orders.OrderState.Empty
import io.github.vaizakhter.papertrader.orders.OrderState.Filled
import io.github.vaizakhter.papertrader.orders.OrderState.Ready
import io.github.vaizakhter.papertrader.orders.OrderState.Rejected
import io.github.vaizakhter.papertrader.orders.OrderState.Submitting
import io.github.vaizakhter.papertrader.orders.OrderState.Unknown
import io.github.vaizakhter.papertrader.storage.OpenResult
import io.github.vaizakhter.papertrader.storage.Reason
import io.github.vaizakhter.papertrader.storage.SaveResult
import io.github.vaizakhter.papertrader.storage.SavedDataTest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

internal class OrderFailuresTest : SavedDataTest() {
    private val phone by lazy { newPhone() }
    private val setup by lazy { OrderSetup(phone) }
    private val order = buy500.withKey("key-1")

    // 0.0001 BTC is $5.11 at $51,075.05 and $4.90 at $49,000.00.
    private val small = btcInput(Side.Buy, 10_000)

    private fun OrderSetup.becomeUnknown(isSaved: Boolean) {
        openPopup()
        failFrom { if (isSaved) it.isSaved else it.isInsert }
        confirm()
        assertEquals(Unknown(order), state)
    }

    private fun OrderSetup.reopen(): OpenResult = wait { ledger.open() }

    @Test
    fun `X-10 F-23 a failed save leaves the balances, and the next try has a new key`() =
        with(setup) {
            openPopup()
            failOnce { it.isInsert }

            confirm()

            assertEquals(Rejected(order, Reason.SaveFailed), state)
            assertEquals(newUser, wallet)
            assertEquals(listOf("save_failed"), rows.map { it.reason })

            engine.handle(TicketEvent.Dismiss(keepsAmount = true, market(PRICE)))
            assertEquals(Ready(buy500), state)
            engine.review()
            confirm()
            assertEquals("key-2", assertIs<Filled>(state).order.id)
            assertEquals(950_000, wallet.usd.value)
        }

    @Test
    fun `X-11 a save that reports an error but is in the database shows as filled`() =
        with(setup) {
            openPopup()
            failOnce { it.isSaved }

            confirm()

            assertEquals("key-1", assertIs<Filled>(state).order.id)
            assertEquals(950_000, wallet.usd.value)
            assertEquals(1, rows.size)
        }

    @Test
    fun `SM-5 Check now finds the order that was saved`() =
        with(setup) {
            becomeUnknown(isSaved = true)
            repair()
            assertEquals(OpenResult.Ready, reopen())

            wait { engine.checkSaved() }

            assertEquals("key-1", assertIs<Filled>(state).order.id)
            assertEquals(950_000L to 978_951L, wallet.usd.value to wallet.btc.value)
            assertEquals(listOf("key-1"), ledger.sent)
        }

    @Test
    fun `SM-5 Check now does not find the order and never sends it again`() =
        with(setup) {
            becomeUnknown(isSaved = false)
            repair()
            assertEquals(OpenResult.Ready, reopen())

            wait { engine.checkSaved() }

            assertEquals(Rejected(order, Reason.SaveFailed), state)
            assertEquals(newUser, wallet)
            assertEquals(emptyList(), rows)
            assertEquals(listOf("key-1"), ledger.sent)
        }

    // The order would fill at the price of Confirm, so only the saved row can give this reason.
    private fun OrderSetup.saveAsUnderMinimum() {
        val saved = wait { trader.ledger.save(small.withKey("key-1"), Price(4_900_000)) }
        assertEquals(SaveResult.NotFilled(Reason.UnderMinimum), saved)
    }

    private fun OrderSetup.assertSavedReason() {
        assertEquals(Rejected(small.withKey("key-1"), Reason.UnderMinimum), state)
        assertEquals(newUser, wallet)
        assertEquals(listOf("under_minimum"), rows.map { it.reason })
    }

    @Test
    fun `SM-5 an unclear save finds the saved rejection at once, with its reason`() =
        with(setup) {
            saveAsUnderMinimum()
            openPopup(small)
            failOnce { it.isSaved }

            confirm()

            assertSavedReason()
        }

    @Test
    fun `SM-5 Check now finds the saved rejection, with its reason`() =
        with(setup) {
            saveAsUnderMinimum()
            openPopup(small)
            failFrom { true }
            confirm()
            assertEquals(Unknown(small.withKey("key-1")), state)
            repair()
            assertEquals(OpenResult.Ready, reopen())

            wait { engine.checkSaved() }

            assertSavedReason()
            assertEquals(listOf("key-1"), ledger.sent)
        }

    @Test
    fun `SM-5 it stays Unknown while the order cannot be looked for`() =
        with(setup) {
            becomeUnknown(isSaved = true)

            repair()
            phone.opensDatabase = false
            assertEquals(OpenResult.CannotOpen, reopen())
            wait { engine.checkSaved() }
            assertEquals(Unknown(order), state)

            phone.opensDatabase = true
            assertEquals(OpenResult.Ready, reopen())
            failFrom { it.isRead }
            wait { engine.checkSaved() }
            assertEquals(Unknown(order), state)

            repair()
            wait { engine.checkSaved() }
            assertIs<Filled>(state)
            assertEquals(listOf("key-1"), ledger.sent)
        }

    @Test
    fun `SM-5 looking for the order changes nothing outside Unknown`() =
        with(setup) {
            openPopup()
            val popup = state

            wait { engine.checkSaved() }
            assertEquals(popup, state)

            ledger.beforeSave = { awaitCancellation() }
            confirm()
            wait { engine.checkSaved() }
            assertEquals(Submitting(order, Price(PRICE)), state)
        }

    @Test
    fun `SM-5 a late answer for a closed order does not end the next order`() =
        with(setup) {
            becomeUnknown(isSaved = true)
            repair()
            reopen()
            val answer = CompletableDeferred<Unit>()
            ledger.afterFind = { answer.await() }
            val check = start { engine.checkSaved() }
            time.runCurrent()

            engine.handle(TicketEvent.Dismiss(keepsAmount = false, market = null))
            assertEquals(Empty, state)
            ledger.beforeSave = { awaitCancellation() }
            openPopup()
            confirm()
            answer.complete(Unit)
            time.runCurrent()

            assertTrue(check.isCompleted)
            assertEquals(Submitting(buy500.withKey("key-2"), Price(PRICE)), state)
        }

    @Test
    fun `F-59 the function returns filled, not filled with its reason, or unknown`() =
        with(setup) {
            price(PRICE)
            assertIs<SaveResult.Filled>(wait { engine.execute(order) })

            failFrom { it.isInsert }
            assertEquals(SaveResult.Unknown, wait { engine.execute(buy500.withKey("key-2")) })

            repair()
            feed.drop()
            assertEquals(
                SaveResult.NotFilled(Reason.PriceLost),
                wait { engine.execute(buy500.withKey("key-3")) },
            )
        }

    @Test
    fun `F-66 a finished order without a live price keeps its filled result`() =
        with(setup) {
            price(PRICE)
            val first = wait { engine.execute(order) }
            feed.drop()

            val second = wait { engine.execute(order) }

            assertIs<SaveResult.Filled>(first)
            assertEquals(first, second)
            assertEquals(950_000, wallet.usd.value)
        }

    // V-9 would stop the app first, and hide the wrong answer.
    @Test
    fun `F-61 a cancelled caller gets no result, because the order may have traded`() =
        with(OrderSetup(phone, stopsOnWrongBalance = false)) {
            price(PRICE)
            ledger.afterSave = { awaitCancellation() }
            var result: SaveResult? = null
            val caller = start { result = engine.execute(order) }
            time.runCurrent()

            caller.cancel()
            time.runCurrent()

            assertEquals(listOf("filled"), rows.map { it.status })
            assertTrue(caller.isCancelled)
            assertEquals(null, result)
        }

    @Test
    fun `F-61 an app that stops during a save never says that nothing was traded`() =
        with(OrderSetup(phone, stopsOnWrongBalance = false)) {
            openPopup()
            ledger.afterSave = { awaitCancellation() }
            confirm()

            app.cancel()
            time.runCurrent()

            assertEquals(listOf("filled"), rows.map { it.status })
            assertEquals(Submitting(order, Price(PRICE)), state)
        }
}
