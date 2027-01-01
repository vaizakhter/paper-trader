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
class LivePrice(
    socket: Socket, network: Network,
    time: TimeSource.WithComparableMarks,     // elapsed time, never the phone's clock (L-10)
    dispatcher: CoroutineDispatcher, random: Random, symbol: String,
) {
    val state: StateFlow<PriceState>          // for screens, at most 4 changes a second
    val shown: StateFlow<ShownPrice>          // the words of 2.3, as often as state
    val candles: Flow<CandleEvent>            // passed on to the chart, never read here
    suspend fun takePrice(): Price?           // the newest good price, or null if not Live
    fun enterForeground()
    fun enterBackground()
    fun changeInterval(interval: String)      // "15m" until it is called. A reconnect keeps the last one
}
data class ShownPrice(
    val status: PriceStatus,
    val lastPrice: Price?,                    // the newest good price since the app started. Live only if status is Live
)
sealed interface PriceStatus {
    data object Connecting : PriceStatus      // no good price since the app started, and not connected
    data object Live : PriceStatus
    data object Waiting : PriceStatus         // connected, no good price
    data object Reconnecting : PriceStatus    // had a good price, and is not connected
    data object Offline : PriceStatus         // wins over Busy, Connecting and Reconnecting
    // left is counted when the status begins. The clock time for "Retry 14:35" is worked out once from it,
    // outside price/ (L-10), and rounded up to the next full minute.
    data class Busy(val left: Duration) : PriceStatus
}
sealed interface CandleEvent {
    data class Update(val update: CandleUpdate) : CandleEvent
    data object Reload : CandleEvent          // an update was lost (L-14) or broken (2.8)
}
```

   Names for part 1, `price-messages`. This one file knows Binance's format (L-22), and it decides nothing about trading.

```kotlin
sealed interface PriceMessage {
    data class GoodPrice(val price: Price, val tradeId: Long) : PriceMessage
    data object BadPrice : PriceMessage       // L-6, also a message that cannot be read at all
    data class Candle(val update: CandleUpdate) : PriceMessage
    data object BrokenCandle : PriceMessage   // a live candle that is broken by 2.8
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

   `Price` and `Satoshis` come from `money/` (K-4).

   Names for part 2, `price-states`. One function decides everything (K-3), and `LivePrice` only runs it in its queue.

```kotlin
data class PriceMemory(
    val state: PriceState = PriceState.Stopped,
    val connection: Int = 0,                  // goes up by 1 on entering Connecting (L-9)
    val lastTradeId: Long? = null,            // null again on a new connection (L-7)
    val since: Duration = Duration.ZERO,      // when the 10 s of 2.2 started
    val askedToWaitUntil: Duration? = null,   // the end of a 429 or 418 wait (L-20)
)
sealed interface PriceEvent {
    data object Foreground : PriceEvent
    data object Background : PriceEvent
    data class SocketOpen(val connection: Int) : PriceEvent
    data class Message(val connection: Int, val message: PriceMessage) : PriceEvent
    data class Lost(val connection: Int) : PriceEvent
    data object Timeout : PriceEvent
    data object RetryDue : PriceEvent
}
// `now` is the time since the app started, as elapsed time.
fun next(memory: PriceMemory, event: PriceEvent, now: Duration): PriceMemory
fun priceToTrade(memory: PriceMemory, now: Duration): Price?   // null unless L-3 is true at `now`
```

   `priceToTrade` checks the 10 s itself, so a timer that fires late cannot let an old price through. The table's `GoodPrice`, `BadPrice`, `OlderPrice` and `Candle` are all `Message`, and `isNewer` tells the first and third apart.

   Names for part 3, `connection`:

```kotlin
interface Socket {
    // Collecting it connects. Cancelling it closes the connection fully before it returns (L-15).
    fun connect(address: String, send: Flow<String>): Flow<SocketEvent>
}
sealed interface SocketEvent {
    data object Open : SocketEvent
    data class Text(val text: String) : SocketEvent   // a binary message arrives as "": unreadable (L-6)
    // Any answer that refuses the connection, for example 429, 418, 403, 451 or 5xx. A 101 that does not open is Closed. A redirect is not followed.
    // retryAfter is null if it is missing or is not a whole number of seconds, such as a date (L-20: then 60 s).
    data class Refused(val status: Int, val retryAfter: Duration?) : SocketEvent
    data object Closed : SocketEvent          // also any error
}
interface Network { val online: StateFlow<Boolean> }
// The real one. It always ends with Refused or Closed, whatever goes wrong. Closing takes at most 2 s:
// then it is cut off, because a close that never ends would block every later try.
internal class BinanceSocket(client: HttpClient) : Socket
```

   Part 3 may be split: 3a is the connection logic against the fake socket, and 3b is `BinanceSocket`. The tests of 3b run on the JVM against a small Ktor server on the same machine, which plays Binance (LT-8). That server is a test library only.

2. **One queue handles everything (L-11).** `takePrice` goes through the same queue as prices and disconnects, so it cannot return a price that has just died.
3. **Tries go on while the phone says it has no network (L-17, L-19).** They are not counted as failures. Waiting only for the network to return was rejected: if iOS reports it wrongly, the app would never connect.
4. **Candle requests come with the chart.** Their failure count, their host and the L-20 wait for REST are built in `add-candle-data`, where the first request is made.
5. **The live price, not a locked quote.** A market order fills at the live price, so no quote with a countdown is offered.

An order uses the exact live WebSocket price. "Live" has no standard time limit, so we chose 10 s.

- **Binance data:** over 7 days, counted second by second, there were 880 quiet periods of 5 s or more, but 18 of 10 s or more. The longest was 14 s. Binance had no data for 169 of 604,800 seconds.
- **Other apps:** price quotes in similar apps last from about 5 to 30 s, and 10 s is common. These are locked quotes, so they are only a guide.
- **Cost:** about 18 times a week, trading pauses and the app reconnects although nothing is broken.

We use the live price, not a locked quote, because a market order fills at the live price.

## Risks / Trade-offs

- [Binance changes its messages] → LT-10 and T-14 run against the real Binance before each proof.
- [iOS does not wait for the server's answer to a close] → Accepted. The app sends the close and uses nothing of the old connection afterwards. On the local test server the old connection ended about 30 ms later. L-15 is about connections that stay open, and none does.
- [iOS repeats a try by itself if the line drops before any answer] → Accepted. The server can see up to 3 requests for one try, and the app counts one failure. After a refusal iOS does not repeat, so L-20 holds.
- [Trading pauses about 18 times a week although nothing is broken] → Accepted, because a frozen price must not look live.
