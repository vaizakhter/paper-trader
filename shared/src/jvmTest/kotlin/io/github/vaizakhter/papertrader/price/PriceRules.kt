package io.github.vaizakhter.papertrader.price

import io.github.vaizakhter.papertrader.money.Price
import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

internal typealias Next = (PriceMemory, PriceEvent, Duration) -> PriceMemory
internal typealias PriceToTrade = (PriceMemory, Duration) -> Price?

private val aCandle = readPriceMessage(candle(), SYMBOL)

// L-3: "connection up, latest price message valid, price from this connection, price under 10 s
// old". 2.2: what each event does to the connection.
private class ModelOfL3(
    private val askedToWaitUntil: Duration?,
) {
    var connection = 0
    var lastTradeId: Long? = null
    private var inForeground = false
    private var dialling = false
    private var up = false
    private var latestIsValid = false
    private var newestPrice = Price(0)
    private var priceConnection = 0
    private var priceAt = Duration.ZERO
    private var tenSecondsFrom = Duration.ZERO

    val shownPrice get() = newestPrice.takeIf { up && latestIsValid }

    fun tradedPrice(now: Duration) =
        shownPrice.takeIf { priceConnection == connection && now - priceAt < 10.seconds }

    fun timeoutIsDue(now: Duration) = (dialling || up) && now - tenSecondsFrom >= 10.seconds

    fun mayRetry(now: Duration) = askedToWaitUntil == null || now >= askedToWaitUntil

    fun handle(
        event: PriceEvent,
        now: Duration,
    ) {
        when (event) {
            PriceEvent.Foreground -> {
                if (!inForeground && mayRetry(now)) dial(now)
                inForeground = true
            }

            PriceEvent.Background -> {
                inForeground = false
                drop()
            }

            PriceEvent.RetryDue -> {
                if (inForeground && !dialling && !up) dial(now)
            }

            PriceEvent.Timeout -> {
                drop()
            }

            is PriceEvent.Lost -> {
                if (event.connection == connection) drop()
            }

            is PriceEvent.SocketOpen -> {
                if (dialling && event.connection == connection) {
                    dialling = false
                    up = true
                    tenSecondsFrom = now
                }
            }

            is PriceEvent.Message -> {
                if (event.connection == connection) {
                    if (event.message == PriceMessage.Lost) drop()
                    if (up) read(event.message, now)
                }
            }
        }
    }

    private fun read(
        message: PriceMessage,
        now: Duration,
    ) {
        when (message) {
            is PriceMessage.GoodPrice -> {
                if (message.tradeId > (lastTradeId ?: -1)) {
                    lastTradeId = message.tradeId
                    newestPrice = message.price
                    priceConnection = connection
                    priceAt = now
                    tenSecondsFrom = now
                    latestIsValid = true
                }
            }

            PriceMessage.BadPrice -> {
                if (latestIsValid) tenSecondsFrom = now
                latestIsValid = false
            }

            is PriceMessage.Candle,
            PriceMessage.BrokenCandle,
            PriceMessage.Lost,
            PriceMessage.Reply,
            -> {}
        }
    }

    private fun dial(now: Duration) {
        connection++
        lastTradeId = null
        latestIsValid = false
        dialling = true
        tenSecondsFrom = now
    }

    private fun drop() {
        dialling = false
        up = false
    }
}

internal fun brokenRule(
    seed: Long,
    sequences: Int,
    next: Next = ::next,
    priceToTrade: PriceToTrade = ::priceToTrade,
): String? {
    val random = Random(seed)
    repeat(sequences) {
        val wait = listOf(null, null, 5.seconds, 40.seconds).random(random)
        val model = ModelOfL3(wait)
        var memory = PriceMemory(askedToWaitUntil = wait)
        var now = Duration.ZERO
        val history = mutableListOf<String>()

        fun check(): String? {
            val expected = model.tradedPrice(now)
            val traded = priceToTrade(memory, now)
            val shown = (memory.state as? PriceState.Live)?.price
            val rule =
                when {
                    traded != null && expected == null -> "1: traded on $traded"
                    traded == null && expected != null -> "2: blocked by mistake"
                    traded != expected -> "3: traded on $traded, not $expected"
                    shown != model.shownPrice -> "3: shows $shown, not ${model.shownPrice}"
                    !getsBackToLive(memory, now, wait, next, priceToTrade) -> "4: stuck"
                    else -> return null
                }
            return "Seed $seed, rule $rule at $now in $memory after\n" +
                history.takeLast(12).joinToString("\n")
        }

        repeat(100) {
            now += steps.random(random)
            check()?.let { return it }
            val event = randomEvent(random, model, now)
            history += "$now $event"
            memory = next(memory, event, now)
            model.handle(event, now)
            check()?.let { return it }
        }
    }
    return null
}

private val steps =
    listOf(0, 0, 1, 100, 100, 1_000, 1_000, 4_000, 9_999, 10_000, 12_000).map { it.milliseconds }

private fun randomEvent(
    random: Random,
    model: ModelOfL3,
    now: Duration,
): PriceEvent {
    if (model.timeoutIsDue(now) && random.nextInt(3) > 0) return PriceEvent.Timeout
    val connection = model.connection - if (random.nextInt(8) == 0) 1 else 0
    val last = model.lastTradeId ?: random.nextLong(1_000)
    return when (random.nextInt(24)) {
        0, 1 -> PriceEvent.Foreground
        2 -> PriceEvent.Background
        3 -> PriceEvent.Lost(connection)
        4 -> PriceEvent.Message(connection, PriceMessage.Lost)
        5, 6 -> PriceEvent.Message(connection, PriceMessage.BadPrice)
        7 -> PriceEvent.Message(connection, aCandle)
        8 -> PriceEvent.Message(connection, PriceMessage.BrokenCandle)
        9 -> PriceEvent.Message(connection, PriceMessage.Reply)
        10, 11, 12 -> if (model.mayRetry(now)) PriceEvent.RetryDue else PriceEvent.Foreground
        13, 14, 15, 16 -> PriceEvent.SocketOpen(connection)
        17, 18 -> price(random, connection, maxOf(0, last - random.nextLong(3)))
        else -> price(random, connection, last + random.nextLong(1, 4))
    }
}

private fun price(
    random: Random,
    connection: Int,
    id: Long,
): PriceEvent {
    val price = Price(random.nextLong(1, 100_000_001))
    return PriceEvent.Message(connection, PriceMessage.GoodPrice(price, id))
}

private fun getsBackToLive(
    from: PriceMemory,
    now: Duration,
    wait: Duration?,
    next: Next,
    priceToTrade: PriceToTrade,
): Boolean {
    val time = maxOf(now, wait ?: now)
    val price = Price(5_107_505)
    var memory = from
    if (memory.state == PriceState.Stopped) memory = next(memory, PriceEvent.Foreground, time)
    if (memory.state == PriceState.Disconnected) memory = next(memory, PriceEvent.RetryDue, time)
    if (memory.state == PriceState.Connecting) {
        memory = next(memory, PriceEvent.SocketOpen(memory.connection), time)
    }
    val newer = PriceMessage.GoodPrice(price, (memory.lastTradeId ?: 0) + 1)
    memory = next(memory, PriceEvent.Message(memory.connection, newer), time)
    return priceToTrade(memory, time) == price
}
