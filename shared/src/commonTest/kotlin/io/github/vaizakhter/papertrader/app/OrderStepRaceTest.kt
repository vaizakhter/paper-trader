package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Side
import io.github.vaizakhter.papertrader.money.priceText
import io.github.vaizakhter.papertrader.price.PriceStatus
import io.github.vaizakhter.papertrader.storage.Outcome
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.time.TimeSource

class OrderStepRaceTest {
    private val clock =
        object : Clock {
            override fun now(): Instant = STEP_START
        }

    private suspend fun await(
        name: String,
        condition: () -> Boolean,
    ) {
        try {
            withTimeout(10.seconds) {
                while (!condition()) {
                    yield()
                }
            }
        } catch (error: Exception) {
            throw IllegalStateException("Waiting for $name", error)
        }
    }

    @Test
    fun `X-13 real threads race Confirm taps Cancel and lost price without a second order`() =
        runTest {
            val ledger = FakeLedger(1_000_000, 0, clock)
            val feed = StepPriceFeed(TimeSource.Monotonic, Dispatchers.Default)
            val app =
                PaperTrader(
                    ledger,
                    feed.livePrice,
                    clock,
                    STEP_REGION,
                    Dispatchers.Default,
                ) {}
            try {
                withContext(Dispatchers.Default) {
                    withTimeout(30.seconds) {
                        app.enterForeground()
                        await("first connection") { feed.isOpen }
                        feed.send(STEP_PRICE)
                        await("first live price") {
                            app.home.value.card.status == PriceStatus.Live &&
                                app.home.value.card.price ==
                                priceText(Price(STEP_PRICE), STEP_REGION)
                        }
                        var modelUsd = 1_000_000L
                        var modelBtc = 0L
                        val ids = mutableSetOf<String>()
                        var filled = 0
                        repeat(80) { round ->
                            val lost = round < 4
                            val connectionsBefore = feed.connections
                            if (round % 20 == 0 && !lost) {
                                feed.send(STEP_PRICE)
                                await("refreshed $round") {
                                    app.home.value.card.status == PriceStatus.Live
                                }
                            }
                            app.openTicket(Side.Buy)
                            app.typeAmount("5")
                            await("ticket ready $round") {
                                app.ticket.value?.isOrderOn == true &&
                                    app.ticket.value?.field == TicketNumber.Exact("5")
                            }
                            app.review()
                            await("confirm on $round") {
                                val step = app.order.value
                                step is OrderStep.Confirm && step.isConfirmOn
                            }
                            val before = ledger.snapshot()
                            val start = CompletableDeferred<Unit>()
                            val actions =
                                buildList {
                                    repeat(4) {
                                        add(
                                            async {
                                                start.await()
                                                app.confirm()
                                            },
                                        )
                                    }
                                    if (round % 5 != 0 || lost) {
                                        add(
                                            async {
                                                start.await()
                                                app.backToTicket()
                                            },
                                        )
                                    }
                                    if (lost) {
                                        add(
                                            async {
                                                start.await()
                                                app.enterBackground()
                                            },
                                        )
                                    }
                                }
                            start.complete(Unit)
                            actions.awaitAll()
                            if (lost) {
                                app.enterForeground()
                                await("returned $round") {
                                    feed.connections > connectionsBefore && feed.isOpen
                                }
                                feed.send(STEP_PRICE)
                                await("live again $round") {
                                    app.home.value.card.status == PriceStatus.Live &&
                                        app.home.value.card.price ==
                                        priceText(Price(STEP_PRICE), STEP_REGION)
                                }
                            }
                            await("settled $round") {
                                app.order.value !is OrderStep.Confirm
                            }
                            val step = app.order.value
                            assertNull(app.banner.value, "Round $round banner")
                            val after = ledger.snapshot()
                            val newRows = after.rows.drop(before.rows.size)
                            assertTrue(
                                newRows.size <= 1,
                                "Round $round saved ${newRows.size} orders",
                            )
                            for (row in newRows) {
                                assertTrue(ids.add(row.id), "Round $round saved an order twice")
                                val outcome = row.outcome
                                if (outcome is Outcome.Filled) {
                                    assertEquals(STEP_PRICE, outcome.price.cents, "Round $round")
                                    if (row.side == Side.Buy) {
                                        modelUsd -= outcome.usd.value
                                        modelBtc += outcome.btc.value
                                    }
                                }
                            }
                            assertEquals(modelUsd, after.storedUsd, "Round $round USD")
                            assertEquals(modelBtc, after.storedBtc, "Round $round BTC")
                            if (step is OrderStep.Filled) {
                                filled++
                                assertEquals(1, newRows.size, "Round $round receipt without row")
                                assertTrue(newRows.single().outcome is Outcome.Filled)
                            }
                            when (step) {
                                null -> {
                                    app.closeTicket()
                                }

                                is OrderStep.Confirm -> {
                                    error("Round $round is still confirming")
                                }

                                is OrderStep.Filled,
                                is OrderStep.Failed,
                                -> {
                                    app.closeOrder()
                                }
                            }
                            await("closed $round") {
                                app.order.value == null && app.ticket.value == null
                            }
                        }
                        assertTrue(filled > 0, "No round filled")
                        val end = ledger.snapshot()
                        assertEquals(
                            end.rows.size,
                            end.rows
                                .map { it.id }
                                .toSet()
                                .size,
                        )
                        assertEquals(end.rows.size, end.saveIds.size)
                    }
                }
            } finally {
                app.close()
            }
        }
}
