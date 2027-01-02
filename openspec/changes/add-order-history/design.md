# Design

## Context

Every order is already saved. Nothing lists them. Pictures are in `design/order-history.png`.

## Goals / Non-Goals

**Goals:**
- No order missing or shown twice, whatever arrives while the user scrolls.

**Non-Goals:**
- Searching, exporting or deleting orders.

## Decisions

1. **Pages continue from the last order number, not from a row count.** With a row count, a new order moves every row and one is shown twice.
2. **The database filters.** Filtering only the loaded rows would hide older matches.
3. **No extra database index.** With 100,000 orders the slowest filter took 3.6 ms on a Mac.

4. **The logic is built before the screen, with these names,** so that the tests can be written first (R-3):

```kotlin
// Everything here is internal.

// storage/OrderPages.kt. SqlLedger implements it, and Ledger does not change.
enum class OrderFilter { All, Buys, Sells, NotFilled }

// hasAnyOrder ignores the filter: it decides which Empty shows (SM-7).
data class OrderPage(val orders: List<SavedOrder>, val hasMore: Boolean, val hasAnyOrder: Boolean)

interface OrderPages {
    // The newest 50 of the filter, with a number below `before`. Null when they cannot be read.
    suspend fun page(filter: OrderFilter, before: Long?): OrderPage?
}

// orders/HistoryState.kt: the table of SM-7. Every state with orders has them newest first.
sealed interface HistoryState {
    data object Loading
    data class Empty(val hasAnyOrder: Boolean)
    data class Ready(val orders: List<SavedOrder>)
    data class LoadingMore(val orders: List<SavedOrder>)
    data class MoreFailed(val orders: List<SavedOrder>)
    data class End(val orders: List<SavedOrder>)
    data object Failed
}
sealed interface HistoryEvent {
    data class FirstNone(val hasAnyOrder: Boolean)
    data class FirstSome(val page: OrderPage)
    data object FirstFailed
    data object NearEnd
    data class PageOK(val page: OrderPage)
    data object PageFailed
    data class OrderSaved(val order: SavedOrder)
    data object Retry
    data object Reset
}
fun nextHistory(state: HistoryState, event: HistoryEvent): HistoryState

// orders/OrderHistory.kt
class OrderHistory(pages: OrderPages, scope: CoroutineScope) {
    val filter: StateFlow<OrderFilter>
    val state: StateFlow<HistoryState>
    fun open()                       // the first page, always with All (F-64)
    fun choose(filter: OrderFilter)
    fun rowsLeftBelow(count: Int)    // loads the next page at 10 or fewer (F-41)
    fun retry()
    fun orderSaved(order: SavedOrder)
    fun startOver()                  // F-44
}

// orders/DayHeading.kt
sealed interface DayHeading {
    data object Today
    data object Yesterday
    data class On(val date: String)  // "29 Dec 2026"
}
fun dayHeading(at: Instant, now: Instant, region: Region): DayHeading
```

The running order ("In progress") comes from the order engine and is not part of `HistoryState`.

5. **Kotlin gives the page finished texts, with these names.** `OrderFilter` and `DayHeading` become public, because the screen reads them.

```kotlin
// app/HistoryScreen.kt
data class HistoryScreen(val filter: OrderFilter, val running: RunningOrder?, val list: HistoryList)

// The price taken at the tap on Confirm, the amount as it was typed ("$500.00" or "0.17150000 BTC"),
// and the time of that tap ("14:46").
data class RunningOrder(val side: Side, val time: String, val price: String, val amount: String)

sealed interface HistoryList {
    data object Loading
    data class Empty(val hasAnyOrder: Boolean)
    data class Orders(val cards: List<OrderCard>, val end: ListEnd)
    data object Failed
}
enum class ListEnd { Nothing, LoadingMore, CouldNotLoad }

// heading is null when the day is the same as on the card above (F-72).
data class OrderCard(
    val number: Long, val heading: DayHeading?, val side: Side, val time: String, val outcome: CardOutcome,
)
sealed interface CardOutcome {
    // quantity without "BTC" and without a sign. receipt is the Order filled screen of this order,
    // with the balances after it.
    data class Filled(val price: String, val quantity: String, val total: String, val receipt: OrderStep.Filled)
    // fullTime is "31 Dec 2026, 14:45:08".
    data class NotFilled(val amount: String, val reason: NotFilledReason, val fullTime: String)
}
enum class NotFilledReason { PriceMoved, ConnectionDropped, DidNotGoThrough }

// app/PaperTrader.kt. A new constructor value, before keepAwakeFor: pages: OrderPages
val history: StateFlow<HistoryScreen>
fun openHistory()                       // always with All (F-64)
fun closeHistory()                      // stops the midnight update. Nothing is loaded while it is closed
fun chooseFilter(filter: OrderFilter)
fun rowsLeftBelow(count: Int)
fun retryHistory()
```

   - Every saved order, filled or not, is added once. A not filled order is read with `Ledger.find`, because its result has no order number.
   - Each time the database is read again (`tryAgain`, `startFresh`, `checkNow`), the page starts over (F-44).
   - At midnight, and when the app returns, the headings are worked out again (F-72).

## Risks / Trade-offs

- [A new order arrives while a page loads] → T-17 plays this at random and compares the rows with the ledger after every event.
