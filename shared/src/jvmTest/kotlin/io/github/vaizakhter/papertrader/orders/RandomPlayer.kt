package io.github.vaizakhter.papertrader.orders

import io.github.vaizakhter.papertrader.money.Amount
import io.github.vaizakhter.papertrader.money.Balances
import io.github.vaizakhter.papertrader.money.Cents
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Side
import io.github.vaizakhter.papertrader.orders.OrderState.Submitting
import io.github.vaizakhter.papertrader.orders.OrderState.Unknown
import io.github.vaizakhter.papertrader.storage.OpenResult
import io.github.vaizakhter.papertrader.storage.OrderModel
import io.github.vaizakhter.papertrader.storage.OrderRequest
import io.github.vaizakhter.papertrader.storage.Reason
import io.github.vaizakhter.papertrader.storage.TestPhone
import io.github.vaizakhter.papertrader.storage.savedReasons
import kotlinx.coroutines.delay
import kotlin.random.Random
import kotlin.random.nextLong
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** What the database does with a save. */
internal enum class Ending { Works, FailsOnce, FailsAfterCommit, GoneBefore, GoneAfter }

private class Running(
    val order: OrderRequest,
    val price: Price?,
    val ending: Ending,
    val endsAt: Duration,
)

/** Plays random events, and says after each one what SM-5 and the second balances expect. */
internal class RandomPlayer(
    private val setup: OrderSetup,
    private val phone: TestPhone,
    private val random: Random,
) {
    val events = ArrayDeque<String>()
    val seen = mutableSetOf<String>()
    private val model = OrderModel()
    private var cents = PRICE
    private var pricedAt: Duration? = null
    private var isOpen = true
    private var running: Running? = null
    private var savedUnseen: Running? = null
    private var expected = "Empty"
    private var confirmed = 0

    private val livePrice: Price?
        get() = pricedAt?.takeIf { setup.now - it < 10.seconds }?.let { Price(cents) }

    private val market: Market?
        get() =
            livePrice?.takeIf { isOpen }?.let {
                Market(it, Balances(model.wallet.usd, model.wallet.btc))
            }

    fun playOne() {
        when (random.nextInt(100)) {
            in 0..<25 -> newPrice()
            in 25..<28 -> loseConnection()
            in 28..<30 -> background()
            in 30..<45 -> pass(random.nextLong(0L..2_500).milliseconds)
            in 45..<62 -> type()
            in 62..<76 -> review()
            in 76..<88 -> confirm()
            in 88..<90 -> send(TicketEvent.Cancel)
            in 90..<91 -> send(TicketEvent.InputCleared)
            in 91..<97 -> send(TicketEvent.Dismiss(random.nextBoolean(), market))
            else -> checkNow()
        }
        check()
    }

    private fun note(event: String) {
        events += "${setup.now} $event"
        if (events.size > 50) events.removeFirst()
    }

    private fun send(event: TicketEvent) {
        note("$event in ${setup.state}")
        expected = expectedName(setup.state, event)
        val reason = expectedReason(setup.state, event)
        setup.engine.handle(event)
        if (reason != null) assertEquals(reason, reasonIn(setup.state), "after $event")
    }

    private fun reasonIn(state: OrderState): Reason? =
        when (state) {
            is OrderState.Invalid -> state.reason

            is OrderState.ConfirmOff -> state.reason

            is OrderState.Empty,
            is OrderState.Blocked,
            is OrderState.Ready,
            is OrderState.Confirming,
            is OrderState.Submitting,
            is OrderState.Filled,
            is OrderState.Rejected,
            is OrderState.Unknown,
            -> null
        }

    private fun newPrice() {
        if (!setup.feed.isOpen) return pass(1.seconds)
        cents = random.nextLong(4_000_000L..6_500_000)
        setup.price(cents)
        pricedAt = setup.now
        market?.let { send(TicketEvent.PriceFresh(it)) }
    }

    private fun loseConnection() {
        setup.feed.drop()
        setup.time.runCurrent()
        stale()
    }

    private fun background() {
        setup.feed.livePrice.enterBackground()
        setup.time.runCurrent()
        stale()
        check()
        pass(random.nextLong(0L..3_000).milliseconds)
        setup.feed.livePrice.enterForeground()
        setup.time.runCurrent()
    }

    private fun stale() {
        pricedAt = null
        send(TicketEvent.PriceStale)
    }

    private fun pass(time: Duration) {
        note("$time pass")
        setup.pass(time)
        running?.takeIf { it.endsAt <= setup.now }?.let { end(it) }
        if (pricedAt != null && livePrice == null) {
            check()
            stale()
        }
    }

    private fun type() {
        val input = randomInput()
        val now = market
        val against = now?.let { reasonAgainst(input, it) }
        when {
            random.nextInt(20) == 0 -> send(TicketEvent.InputInvalid(null, null))
            against == null -> send(TicketEvent.InputValid(input, now))
            else -> send(TicketEvent.InputInvalid(input, against))
        }
    }

    private fun randomInput(): OrderInput {
        val side = if (random.nextBoolean()) Side.Buy else Side.Sell
        val has = model.wallet
        val isWhole = random.nextInt(5) == 0
        val share = if (isWhole) 100 else random.nextLong(1L..110)
        val usd = if (random.nextInt(8) == 0) random.nextLong(400L..600) else null
        return when {
            usd != null -> {
                OrderInput(side, Amount.Usd(Cents(usd)), wholeBalance = false)
            }

            side == Side.Sell -> {
                btcInput(side, maxOf(1, has.btc.value * share / 100), isWhole)
            }

            else -> {
                OrderInput(
                    side,
                    Amount.Usd(Cents(maxOf(1, has.usd.value * share / 100))),
                    isWhole,
                )
            }
        }
    }

    private fun review() {
        note("review in ${setup.state}")
        expected = expectedName(setup.state, OrderEvent.Review(""))
        setup.engine.review()
    }

    private fun confirm() {
        note("confirm in ${setup.state}")
        val before = setup.state
        expected = expectedName(before, OrderEvent.Confirm(livePrice))
        val ending = if (random.nextInt(3) == 0) Ending.entries.random(random) else Ending.Works
        val wait = if (random.nextBoolean()) 0 else random.nextLong(1L..5_000)
        if (before is OrderState.Confirming) {
            setup.ledger.beforeSave = {
                delay(wait)
                prepare(ending)
            }
            running = Running(before.order, livePrice, ending, setup.now + wait.milliseconds)
            confirmed++
        }
        repeat(random.nextInt(1, 4)) { setup.engine.confirm() }
        setup.time.runCurrent()
        running?.takeIf { it.endsAt <= setup.now }?.let { end(it) }
    }

    private fun prepare(ending: Ending) =
        when (ending) {
            Ending.Works -> setup.repair()
            Ending.FailsOnce -> setup.failOnce { it.isInsert }
            Ending.FailsAfterCommit -> setup.failOnce { it.isSaved }
            Ending.GoneBefore -> setup.failFrom { true }
            Ending.GoneAfter -> setup.failFrom { it.isSaved }
        }

    private fun end(ended: Running) {
        running = null
        seen += ended.ending.name
        val reasons = model.reasons(ended.order, ended.price)
        when (ended.ending) {
            Ending.GoneBefore, Ending.GoneAfter -> {
                expected = "Unknown"
                isOpen = false
                savedUnseen = ended.takeIf { it.ending == Ending.GoneAfter && reasons.isEmpty() }
                return
            }

            Ending.FailsOnce -> {
                expectRejected(reasons.ifEmpty { setOf("save_failed") })
            }

            Ending.Works, Ending.FailsAfterCommit -> {
                if (reasons.isEmpty()) {
                    fill(
                        ended,
                    )
                } else {
                    expectRejected(refusedReasons(ended, reasons))
                }
            }
        }
        setup.repair()
    }

    // The ledger cannot tell a refused order from a failed one after an error at its commit.
    private fun refusedReasons(
        ended: Running,
        reasons: Set<String>,
    ) = if (ended.ending == Ending.Works) reasons else reasons + "save_failed"

    private fun expectRejected(reasons: Set<String>) {
        expected = "Rejected"
        val reason: Reason = (setup.state as OrderState.Rejected).reason
        assertTrue(reason in reasons.map { savedReasons[it] }, "$reason, not $reasons")
    }

    private fun fill(ended: Running) {
        expected = "Filled"
        model.add(model.filledRow(ended.order, checkNotNull(ended.price), phone.time))
    }

    private fun checkNow() {
        if (isOpen) return
        val opens = random.nextInt(4) != 0
        note("check now, opens: $opens, in ${setup.state}")
        phone.opensDatabase = opens
        setup.repair()
        val result = setup.wait { setup.ledger.open() }
        assertEquals(if (opens) OpenResult.Ready else OpenResult.CannotOpen, result)
        if (opens) {
            val before = setup.state
            val found = savedUnseen
            expected = "Rejected"
            found?.let { fill(it) }
            if (before !is Unknown) expected = nameOf(before)
            savedUnseen = null
            isOpen = true
            phone.drivers.subList(0, phone.drivers.size - 1).clear()
        }
        setup.wait { setup.engine.checkSaved() }
    }

    private fun check() {
        val state = setup.state
        seen += nameOf(state)
        assertEquals(expected, nameOf(state))
        assertEquals(running != null, state is Submitting)
        if (state is Submitting) assertEquals(running?.price, state.price)
        if (isOpen) assertEquals(model.wallet, setup.ledger.wallet.value)
        assertEquals(confirmed, setup.ledger.sent.size)
    }

    fun checkRows() {
        while (running != null) pass(1.seconds)
        check()
        while (!isOpen) checkNow()
        assertEquals(model.rows, setup.rows.filter { it.status == "filled" })
        assertEquals(
            confirmed,
            setup.ledger.sent
                .toSet()
                .size,
        )
    }
}
