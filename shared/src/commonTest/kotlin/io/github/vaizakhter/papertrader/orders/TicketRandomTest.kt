package io.github.vaizakhter.papertrader.orders

import io.github.vaizakhter.papertrader.money.Amount
import io.github.vaizakhter.papertrader.money.AmountUnit
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Region
import io.github.vaizakhter.papertrader.money.Side
import io.github.vaizakhter.papertrader.money.allRegions
import io.github.vaizakhter.papertrader.money.readTyped
import io.github.vaizakhter.papertrader.money.unitedStates
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

private const val TAPS = 20_000

// Up to this amount and price every sum of the model fits in 64 bits.
private const val LARGEST_TO_CONVERT = 90_000_000_000L
private const val HIGHEST_PRICE = 100_000_000L

private const val IGNORED = "abcXYZ$ -+%"

class TicketRandomTest {
    // To repeat a failed run, put its printed seed here.
    private val seed = Random.nextLong()

    @Test
    fun `F-10 random taps in any order give the amount of a second model`() {
        val player = TicketPlayer(Random(seed))
        repeat(TAPS) { step ->
            try {
                player.tap()
                player.check()
            } catch (error: Throwable) {
                val last = player.taps.takeLast(10).joinToString("\n")
                fail("Seed $seed, step $step: ${error.message}\nafter:\n$last", error)
            }
        }
        assertEquals(Meant.NAMES, player.seen, "Seed $seed")
    }
}

private sealed interface Meant {
    data object Empty : Meant

    data class Whole(
        val value: Long,
    ) : Meant

    data class TooManyDecimals(
        val whole: String,
        val fraction: String,
    ) : Meant

    data class Part(
        val share: Share,
        val value: Long,
        val balance: Long,
    ) : Meant

    companion object {
        val NAMES = setOf("Empty", "Whole", "TooManyDecimals", "Part")
    }
}

private class TicketPlayer(
    private val random: Random,
) {
    val taps = mutableListOf<String>()
    val seen = mutableSetOf<String>()

    private var ticket = openTicket(Side.Buy)
    private var region: Region = unitedStates

    private var side = Side.Buy
    private var unit = AmountUnit.Usd
    private var meant: Meant = Meant.Empty
    private var text: String? = null
    private var lastBalance = 0L

    fun tap() {
        when (random.nextInt(9)) {
            0, 1 -> enterAnything()
            2 -> enterBalance()
            3 -> clear()
            4 -> changeSide()
            5, 6 -> changeUnit()
            7 -> choose()
            8 -> changeRegion()
        }
    }

    fun check() {
        seen += meant::class.simpleName.orEmpty()
        assertEquals(side, ticket.side)
        assertEquals(unit, ticket.unit)
        val market = if (random.nextBoolean()) fits else null
        when (val meant = meant) {
            Meant.Empty -> {
                assertEquals(Entry.Nothing, ticket.entry)
                assertEquals(TicketEvent.InputCleared, ticket.event(market))
            }

            is Meant.TooManyDecimals -> {
                assertEquals(Entry.Typed(text.orEmpty(), null), ticket.entry)
                assertEquals(TicketEvent.InputInvalid(null, null), ticket.event(market))
            }

            is Meant.Whole -> {
                checkOrder(amountIn(unit, meant.value), wholeBalance = false, market)
                checkText(amountIn(unit, meant.value))
            }

            is Meant.Part -> {
                val spent = if (side == Side.Buy) AmountUnit.Usd else AmountUnit.Btc
                assertTrue(meant.value in 0..meant.balance)
                assertEquals(
                    Entry.Part(meant.share, amountIn(spent, meant.value)),
                    ticket.entry,
                )
                checkOrder(
                    amountIn(spent, meant.value),
                    wholeBalance = side == Side.Sell && meant.share == Share.Max,
                    market,
                )
            }
        }
    }

    private fun checkOrder(
        amount: Amount,
        wholeBalance: Boolean,
        market: Market?,
    ) {
        val input = OrderInput(side, amount, wholeBalance)
        assertEquals(TicketEvent.InputValid(input, market), ticket.event(market))
    }

    private fun checkText(amount: Amount) {
        val shown = ticket.text().orEmpty()
        assertEquals(amount, readTyped(shown, unit, region), "'$shown' is read")
        text?.let { assertEquals(it, shown) }
    }

    private fun enterAnything() {
        val whole = digits(random.nextInt(if (unit == AmountUnit.Usd) 7 else 4))
        val least = if (whole.isEmpty()) 1 else 0
        enter(whole, digits(random.nextInt(least, decimals(unit) + 2)))
    }

    // A typed amount equal to the balance is where a wrong `wholeBalance` could hide.
    private fun enterBalance() {
        val all = padded(lastBalance, unit)
        enter(all.dropLast(decimals(unit)), all.takeLast(decimals(unit)))
    }

    private fun enter(
        whole: String,
        fraction: String,
    ) {
        val clean = if (fraction.isEmpty()) whole else whole + region.decimalPoint + fraction
        val fits = fraction.length <= decimals(unit)
        if (fits && random.nextInt(4) == 0) {
            val pasted = if (unit == AmountUnit.Usd) " $$clean " else " $clean BTC "
            taps += "paste '$pasted'"
            ticket = ticket.paste(pasted, region)
        } else {
            val noisy = withIgnored(clean)
            taps += "type '$noisy'"
            ticket = ticket.type(noisy, region)
        }
        text = clean
        meant =
            if (fits) {
                Meant.Whole(valueOf(whole, fraction, unit))
            } else {
                Meant.TooManyDecimals(whole, fraction)
            }
    }

    private fun clear() {
        taps += "type nothing"
        ticket = ticket.type("", region)
        meant = Meant.Empty
    }

    private fun changeSide() {
        side = if (side == Side.Buy) Side.Sell else Side.Buy
        taps += "switch to $side"
        ticket = ticket.switchSide(side)
        meant = Meant.Empty
    }

    private fun changeUnit() {
        val before = meant
        if (before is Meant.Whole && before.value > LARGEST_TO_CONVERT) return
        val price = random.nextLong(1_000_000, HIGHEST_PRICE + 1)
        unit = if (unit == AmountUnit.Usd) AmountUnit.Btc else AmountUnit.Usd
        taps += "switch to $unit at $price"
        ticket = ticket.switchUnit(unit, Price(price), region)
        meant =
            when (before) {
                Meant.Empty -> before
                is Meant.Part -> before
                is Meant.Whole -> Meant.Whole(converted(before.value, price))
                is Meant.TooManyDecimals -> readAgain(before)
            }
    }

    private fun converted(
        value: Long,
        price: Long,
    ): Long {
        val new = if (unit == AmountUnit.Btc) value * COIN / price else value * price / COIN
        val all = padded(new, unit)
        text = all.dropLast(decimals(unit)) + region.decimalPoint + all.takeLast(decimals(unit))
        return new
    }

    private fun readAgain(before: Meant.TooManyDecimals): Meant {
        if (before.fraction.length > decimals(unit)) return before
        return Meant.Whole(valueOf(before.whole, before.fraction, unit))
    }

    private fun choose() {
        val share = Share.entries.random(random)
        val balance = if (random.nextInt(5) == 0) 0 else random.nextLong(4, 1_000_000_000_000)
        val other = random.nextLong(1_000)
        taps += "choose $share of $balance"
        ticket =
            when (side) {
                Side.Buy -> ticket.choose(share, balances(usd = balance, btc = other))
                Side.Sell -> ticket.choose(share, balances(usd = other, btc = balance))
            }
        lastBalance = balance
        if (balance == 0L) return
        val quarters =
            when (share) {
                Share.Quarter -> 1
                Share.Half -> 2
                Share.ThreeQuarters -> 3
                Share.Max -> 4
            }
        meant = Meant.Part(share, balance * quarters / 4, balance)
    }

    // The spec does not say what text that is no amount looks like in another region.
    private fun changeRegion() {
        if (meant is Meant.TooManyDecimals) return
        val to = allRegions.random(random)
        taps += "change the region to ${allRegions.indexOf(to)}"
        ticket = ticket.changeRegion(region, to)
        region = to
        text = null
    }

    private fun withIgnored(clean: String): String {
        val noisy = StringBuilder(clean)
        repeat(random.nextInt(3)) {
            val ignored = (IGNORED + region.thousands).random(random)
            noisy.insert(random.nextInt(noisy.length + 1), ignored.toString())
        }
        return noisy.toString()
    }

    private fun digits(length: Int): String =
        (1..length).joinToString("") { random.nextInt(10).toString() }
}

private const val COIN = 100_000_000L

private fun decimals(unit: AmountUnit): Int =
    when (unit) {
        AmountUnit.Usd -> 2
        AmountUnit.Btc -> 8
    }

private fun padded(
    value: Long,
    unit: AmountUnit,
): String = value.toString().padStart(decimals(unit) + 1, '0')

private fun valueOf(
    whole: String,
    fraction: String,
    unit: AmountUnit,
): Long = (whole + fraction.padEnd(decimals(unit), '0')).toLong()

private fun amountIn(
    unit: AmountUnit,
    value: Long,
): Amount =
    when (unit) {
        AmountUnit.Usd -> usd(value)
        AmountUnit.Btc -> btc(value)
    }
