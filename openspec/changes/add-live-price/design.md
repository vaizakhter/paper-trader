# Design

## Context

The fake network and clock exist from setup, but no connection to Binance does. The price part owns the only connection and knows nothing about wallets, orders, the database or screens. It reports the price and whether it is safe to trade on, the connection state, and candle updates for the chart. The 10,000 symbols in LT-7 are a stress test, not a feature.

## Goals / Non-Goals

**Goals:**
- One place that decides whether trading is allowed.
- Recovery without the user doing anything.

**Non-Goals:**
- Showing the price on a finished screen (`add-home`, `add-bitcoin-screen`).
- Several symbols in the app. The symbol is an input only so that the code can be reused and stress tested.

## Decisions

1. **Names for the test writer (R-3).**

```kotlin
sealed interface PriceState {
    data object Stopped : PriceState
    data object Connecting : PriceState
    data object Waiting : PriceState
    data class Live(val price: Price) : PriceState
    data object Disconnected : PriceState
}
class LivePrice(socket: Socket, clock: Clock, network: Network, random: Random, symbol: String) {
    val state: StateFlow<PriceState>          // for screens, at most 4 changes a second
    val candles: Flow<CandleUpdate>           // passed on to the chart, never read here
    suspend fun takePrice(): Price?           // the newest good price, or null if not Live
    fun enterForeground()
    fun enterBackground()
}
```

   Names for part 1, `price-messages`. This one file knows Binance's format (L-22), and it decides nothing about trading.

```kotlin
sealed interface PriceMessage {
    data class GoodPrice(val price: Price, val tradeId: Long) : PriceMessage
    data object BadPrice : PriceMessage       // L-6, also a message that cannot be read at all
    data class Candle(val update: CandleUpdate) : PriceMessage
    data object BrokenCandle : PriceMessage   // a candle with a field that cannot be read (L-6)
    data object Lost : PriceMessage           // a reply with an error, or serverShutdown
    data object Reply : PriceMessage          // a successful reply, ignored
}
data class CandleUpdate(
    val interval: String, val start: Instant,
    val open: Price, val high: Price, val low: Price, val close: Price,
    val volume: Satoshis, val trades: Long, val finished: Boolean,
)
fun readPriceMessage(text: String, symbol: String): PriceMessage
fun isNewer(tradeId: Long, last: Long?): Boolean   // L-7. `last` is null on a new connection
```

   `Price` and `Satoshis` come from `money/` (K-4). The names for parts 2 and 3 are added before their tests are written.

2. **One queue handles everything (L-11).** `takePrice` goes through the same queue as prices and disconnects, so it cannot return a price that has just died.
3. **The live price, not a locked quote.** A market order fills at the live price, so no quote with a countdown is offered.

An order uses the exact live WebSocket price. "Live" has no standard time limit, so we chose 10 s.

- **Binance data:** over 7 days, counted second by second, there were 880 quiet periods of 5 s or more, but 18 of 10 s or more. The longest was 14 s. Binance had no data for 169 of 604,800 seconds.
- **Other apps:** price quotes in similar apps last from about 5 to 30 s, and 10 s is common. These are locked quotes, so they are only a guide.
- **Cost:** about 18 times a week, trading pauses and the app reconnects although nothing is broken.

We use the live price, not a locked quote, because a market order fills at the live price.

## Risks / Trade-offs

- [Binance changes its messages] → LT-10 and T-14 run against the real Binance before each proof.
- [Trading pauses about 18 times a week although nothing is broken] → Accepted, because a frozen price must not look live.
