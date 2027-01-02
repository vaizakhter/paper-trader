package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.money.AmountUnit
import io.github.vaizakhter.papertrader.money.Cents
import io.github.vaizakhter.papertrader.money.Satoshis
import io.github.vaizakhter.papertrader.money.Side
import io.github.vaizakhter.papertrader.money.btcText
import io.github.vaizakhter.papertrader.money.usdText
import io.github.vaizakhter.papertrader.orders.Share
import io.github.vaizakhter.papertrader.storage.OpenResult
import io.github.vaizakhter.papertrader.storage.Outcome
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

private const val STEPS = 5_000
private val AMOUNTS = listOf("5", "200", "500", "1000", "0.005", "0.01", "0.1", "0.19", "0.2")

@OptIn(ExperimentalCoroutinesApi::class)
class OrderStepRandomTest {
    // To repeat a failed run, put its printed seed here.
    @Test
    fun `M-2 F-62 X-13 random taps prices lost connections and save errors keep the books`() {
        val seed = Random.nextLong()
        println("OrderStep fuzz seed: $seed")
        val random = Random(seed)
        runTest {
            val app = OrderApp(this)
            val events = mutableListOf<String>()
            try {
                app.start()
                val test = this
                val ledger = app.ledger
                val feed = app.feed
                var modelUsd = 1_000_000L
                var modelBtc = 0L
                val ids = mutableSetOf<String>()
                var connected = true
                var lastPriceAt = test.testScheduler.currentTime - 300
                var lastPrice = STEP_PRICE
                ledger.saveMode = {
                    when (random.nextInt(100)) {
                        in 0..7 -> SaveMode.RefusedNotSaved
                        in 8..15 -> SaveMode.UnknownNotSaved
                        in 16..23 -> SaveMode.UnknownSaved
                        else -> SaveMode.Normal
                    }
                }
                for (step in 0 until STEPS) {
                    val now = test.testScheduler.currentTime
                    val wasLive = connected && now - lastPriceAt < 10_000
                    val priceBefore = lastPrice
                    val rowsBefore = ledger.rows.size
                    val choice = random.nextInt(100)
                    val label =
                        when {
                            choice < 12 -> {
                                val cents = random.nextInt(4_000_000, 7_000_001).toLong()
                                if (!feed.isOpen) app.awaitOpen()
                                val at = test.testScheduler.currentTime
                                feed.send(cents)
                                lastPriceAt = at
                                lastPrice = cents
                                connected = true
                                app.pass()
                                "price $cents"
                            }

                            choice < 18 -> {
                                feed.drop()
                                connected = false
                                app.pass()
                                "drop"
                            }

                            choice < 28 -> {
                                val wait = (random.nextInt(1, 21) * 250).milliseconds
                                app.pass(wait)
                                "pass $wait"
                            }

                            choice < 36 -> {
                                val side = if (random.nextBoolean()) Side.Buy else Side.Sell
                                app.act { openTicket(side) }
                                "openTicket $side"
                            }

                            choice < 46 -> {
                                val what =
                                    when (random.nextInt(5)) {
                                        0 -> {
                                            val text = AMOUNTS[random.nextInt(AMOUNTS.size)]
                                            app.act { typeAmount(text) }
                                            "type $text"
                                        }

                                        1 -> {
                                            val side =
                                                if (random.nextBoolean()) {
                                                    Side.Buy
                                                } else {
                                                    Side.Sell
                                                }
                                            app.act { switchSide(side) }
                                            "switchSide $side"
                                        }

                                        2 -> {
                                            val unit =
                                                if (random.nextBoolean()) {
                                                    AmountUnit.Usd
                                                } else {
                                                    AmountUnit.Btc
                                                }
                                            app.act { switchUnit(unit) }
                                            "switchUnit $unit"
                                        }

                                        3 -> {
                                            val share =
                                                Share.entries[
                                                    random.nextInt(
                                                        Share.entries.size,
                                                    ),
                                                ]
                                            app.act { chooseShare(share) }
                                            "choose $share"
                                        }

                                        else -> {
                                            app.act { closeTicket() }
                                            "closeTicket"
                                        }
                                    }
                                what
                            }

                            choice < 52 -> {
                                app.act { review() }
                                "review"
                            }

                            choice < 76 -> {
                                app.act { confirm() }
                                "confirm"
                            }

                            choice < 90 -> {
                                val result =
                                    when (random.nextInt(7)) {
                                        0 -> {
                                            app.act { backToTicket() }
                                            "backToTicket"
                                        }

                                        1 -> {
                                            app.act { hide() }
                                            "hide"
                                        }

                                        2 -> {
                                            app.act { closeOrder() }
                                            "closeOrder"
                                        }

                                        3 -> {
                                            app.act { openResult() }
                                            "openResult"
                                        }

                                        4 -> {
                                            app.act { bannerSeen() }
                                            "bannerSeen"
                                        }

                                        5 -> {
                                            app.act { closeTicket() }
                                            "closeTicket"
                                        }

                                        else -> {
                                            app.act { pasteAmount("abc") }
                                            "paste"
                                        }
                                    }
                                result
                            }

                            choice < 96 -> {
                                ledger.nextOpen =
                                    if (random.nextInt(6) == 0) {
                                        OpenResult.CannotOpen
                                    } else {
                                        OpenResult.Ready
                                    }
                                ledger.findFailure =
                                    if (random.nextInt(4) == 0) {
                                        IllegalStateException("The database cannot be read")
                                    } else {
                                        null
                                    }
                                app.act { checkNow() }
                                ledger.nextOpen = OpenResult.Ready
                                ledger.findFailure = null
                                "checkNow"
                            }

                            else -> {
                                ledger.nextOpen =
                                    if (random.nextInt(6) == 0) {
                                        OpenResult.CannotOpen
                                    } else {
                                        OpenResult.Ready
                                    }
                                app.act { tryAgain() }
                                ledger.nextOpen = OpenResult.Ready
                                "tryAgain"
                            }
                        }
                    events += "$step $label"
                    try {
                        assertEquals(
                            ledger.saveIds.size,
                            ledger.saveIds.toSet().size,
                            "Order saved twice",
                        )
                        val newRows = ledger.rows.subList(rowsBefore, ledger.rows.size).toList()
                        for (row in newRows) {
                            assertTrue(ids.add(row.id), "Order saved twice")
                            val outcome = row.outcome
                            if (outcome is Outcome.Filled) {
                                assertTrue(wasLive, "Traded on a price that was not Live")
                                assertEquals(priceBefore, outcome.price.cents, "Wrong trade price")
                                if (row.side == Side.Buy) {
                                    modelUsd -= outcome.usd.value
                                    modelBtc += outcome.btc.value
                                } else {
                                    modelUsd += outcome.usd.value
                                    modelBtc -= outcome.btc.value
                                }
                                assertTrue(modelUsd >= 0 && modelBtc >= 0, "Negative balance")
                            }
                        }
                        val stored = ledger.storedBalances()
                        assertEquals(modelUsd, stored.first.value, "USD balance")
                        assertEquals(modelBtc, stored.second.value, "BTC balance")
                        if (app.portfolio is Portfolio.Ready) {
                            val ready = app.portfolio as Portfolio.Ready
                            assertEquals(usdText(Cents(modelUsd), STEP_REGION), ready.usd)
                            assertEquals(btcText(Satoshis(modelBtc), STEP_REGION), ready.btc)
                        }
                        val order = app.order
                        val banner = app.banner
                        assertTrue(
                            order == null || banner == null,
                            "Order and banner were both set",
                        )
                        if (banner != null) {
                            assertTrue(
                                banner is OrderStep.Filled || banner is OrderStep.Failed,
                                "Banner was not a result",
                            )
                        }
                    } catch (error: Throwable) {
                        throw AssertionError(
                            "Seed $seed, step $step, after:\n" +
                                events.takeLast(15).joinToString("\n"),
                            error,
                        )
                    }
                }
                assertTrue(ledger.rows.any { it.outcome is Outcome.Filled }, "Seed $seed")
            } finally {
                app.close()
            }
        }
    }
}
