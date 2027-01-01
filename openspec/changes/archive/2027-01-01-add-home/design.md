# Design

## Context

Balances and the live price exist, but no screen shows them. The pictures are in `design/home.png`.

## Goals / Non-Goals

**Goals:**
- Balances visible before the network answers.
- One state object from Kotlin, so Swift decides nothing.

**Non-Goals:**
- The BTC/USD card's tap, ">" and small candles, and the Order history row. They come with the features they open.
- A percentage, a graph of the total, or the last orders.

## Decisions

1. **Kotlin sends finished text.** Home gets strings, colours by meaning (up, down, quiet) and what is loading. It never gets a number to work with (K-16).
2. **Home appears in steps.** Balances come from the database, then the price. Neither waits for the other.
3. **The card shows now, and opens later.** The BTC/USD card has its name, price, arrow and status from the start, as plain content. Its tap, its ">" and the candles come with their features, and so does the whole Order history row.
4. **Names.** `app/` joins the parts. Screens see only `HomeState`.

```kotlin
data class HomeState(val portfolio: Portfolio, val card: PriceCard)
sealed interface Portfolio {
    data object Loading : Portfolio
    data class Ready(
        val total: String,
        val isTotalQuiet: Boolean,                    // true only for AsOf
        val line: PortfolioLine,
        val usd: String, val btc: String,
    ) : Portfolio
    data class Failed(val problem: DataProblem) : Portfolio
}
sealed interface PortfolioLine {
    data class Up(val amount: String) : PortfolioLine      // "$9.73", the words and the arrow are in Style
    data class Down(val amount: String) : PortfolioLine
    data class Same(val amount: String) : PortfolioLine
    data class AsOf(val time: String) : PortfolioLine
}
data class PriceCard(
    val price: String?,                               // null until a price was ever known
    val direction: PriceDirection?,                   // null before a second, different price, and when not Live
    val status: PriceStatus,
    val retryTime: String?,                           // only with Busy, worked out once when it begins
)
enum class PriceDirection { Up, Down }

class PaperTrader {                                   // one for the whole app
    val home: StateFlow<HomeState>
    fun enterForeground()                             // the first one also opens the database
    fun enterBackground()                             // saves the last price (F-25), then disconnects (X-8)
    fun tryAgain()
    fun startFresh()                                  // after the question was answered with Start fresh
    fun readRegion()                                  // all text is written again (F-97)
    fun close()
}
```

   SM-6 is one function without side effects, like SM-1 in `DatabaseState.kt` (K-3). The clock, the region, the ledger and the live price are passed in.
5. **The time of "as of".** It is the phone's time when the last good price arrived, or the saved time if no price arrived since the app started. The card shows that same last price.
6. **Region.** `iosMain` reads the separators, grouping, 12 or 24-hour setting and time zone from the phone, because Swift may not use number formatters (K-16). Swift only tells Kotlin when to read them again: on entering foreground, and when iOS says that one of them changed.
7. **Scenarios.** They use `debug.sqlite` with the same ledger and `LivePrice`, and the fake socket and network of `fakes/`. Nothing in a scenario calls Binance.

## Risks / Trade-offs

- [The bottom half looks empty] → Accepted for a calm screen.
