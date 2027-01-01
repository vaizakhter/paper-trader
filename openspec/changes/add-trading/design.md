# Design

## Context

`quote`, `Ledger.save` and `LivePrice.takePrice` exist and are tested. Pictures are in `design/ticket.png`, `design/confirm-and-result.png` and `design/errors.png`.

## Goals / Non-Goals

**Goals:**
- The order's life is one state machine in Kotlin, and the screens only show it.
- The user never has to wonder whether an order went through.

**Non-Goals:**
- Limit orders, fees or trading from full screen.
- iOS notifications.

## Decisions

1. **Names for the test writer (R-3).**

```kotlin
// Everything here is internal, in `orders/`.

// What the user asked for, before there is a key (F-67). `order(id)` adds the key.
data class OrderInput(val side: Side, val amount: Amount, val wholeBalance: Boolean)

// What an order is checked against. It exists only while the price is `Live` and SM-1 is `Ready`.
data class Market(val price: Price, val balances: Balances)

sealed interface OrderState {
    data object Empty
    data class Invalid(val input: OrderInput?, val reason: Reason?)  // both null: not an amount
    data class Blocked(val input: OrderInput)
    data class Ready(val input: OrderInput)
    data class Confirming(val order: OrderRequest)
    data class ConfirmOff(val order: OrderRequest, val reason: Reason)
    data class Submitting(val order: OrderRequest, val price: Price?)  // as taken at Confirm
    data class Filled(val order: SavedOrder)
    data class Rejected(val order: OrderRequest, val reason: Reason)
    data class Unknown(val order: OrderRequest)
}

sealed interface OrderEvent {
    data class Review(val id: String)
    data class Confirm(val price: Price?)  // null: not `Live`
    data class SaveOK(val order: SavedOrder)
    data object SaveFailed
    data object SaveUnknown
    data class RuleFailed(val reason: Reason)
}

// The events that come from outside the engine.
sealed interface TicketEvent : OrderEvent {
    data object InputCleared
    data class InputInvalid(val input: OrderInput?, val reason: Reason?)
    data class InputValid(val input: OrderInput, val market: Market?)  // no market: Blocked
    data class PriceFresh(val market: Market)
    data object PriceStale
    data object Cancel
    data class Dismiss(val keepsAmount: Boolean, val market: Market?)  // Close keeps nothing
}

// one function per SM-5: old state and event in, new state out (K-3)
fun nextOrderState(state: OrderState, event: OrderEvent): OrderState

fun interface Ids {
    fun next(): String
}

class OrderEngine(
    price: LivePrice,
    ledger: Ledger,
    ids: Ids,
    scope: CoroutineScope,         // of the app, so no screen can stop an order (F-61)
    stopsOnWrongBalance: Boolean,  // true in Debug builds (V-9)
) {
    val state: StateFlow<OrderState>
    fun handle(event: TicketEvent)
    fun review()                   // takes a new key
    fun confirm()                  // returns at once, and runs `execute` once in `scope` (F-59)
    suspend fun execute(order: OrderRequest): SaveResult   // filled, not filled or unknown (F-59)
    suspend fun checkSaved(): Boolean  // in `Unknown`, after SM-1 `Retry`: looks for the key. False only when the look-up failed
}
```

   `Cancel` needs no market: `Confirming` still fits, and the reason of `ConfirmOff` says whether the price or the amount is the problem. The app, which owns SM-1, sends `ReadFailed` when the order becomes `Unknown`, and opens the database before `checkSaved`.

2. **The engine belongs to the app, not to the sheet.** That is why closing the sheet cannot stop an order.
3. **A confirmation step, although it adds a tap.** It shows the live price and what the balances will be. Without it, a wrong tap trades at once.
4. **The engine does not decide on a missing price.** It passes the result of `takePrice` to `Ledger.save`, even when it is null. The ledger checks the key first, so a finished order returns its saved result (F-66).
5. **After an unclear save, look for the key.** Sending the order again was rejected, because it is the one way to trade twice.
6. **What is typed is one value with plain functions, and the screen only passes on taps.** Names for the test writer:

```kotlin
// Everything here is internal, in `orders/Ticket.kt`.

enum class Share { Quarter, Half, ThreeQuarters, Max }

data class Ticket(val side: Side, val unit: AmountUnit, val entry: Entry)

sealed interface Entry {
    data object Nothing
    data class Typed(val text: String, val amount: Amount?)   // null: not an amount
    data class Part(val share: Share, val amount: Amount)     // always of the balance being spent
}

fun openTicket(side: Side): Ticket                            // empty, in USD (F-47)
fun Ticket.type(text: String, region: Region): Ticket         // drops characters no amount can have (F-50)
fun Ticket.paste(text: String, region: Region): Ticket        // refuses instead of dropping (F-98)
fun Ticket.switchSide(side: Side): Ticket                     // clears the entry, keeps the unit
fun Ticket.switchUnit(unit: AmountUnit, price: Price, region: Region): Ticket   // F-48
fun Ticket.choose(share: Share, balances: Balances): Ticket   // F-10. No change when nothing can be spent
fun Ticket.changeRegion(from: Region, to: Region): Ticket     // F-97: same value, new text
fun Ticket.event(market: Market?): TicketEvent                // `InputCleared`, `InputInvalid` or `InputValid`
```

   - `Typed.text` is what the field shows: digits and the region's decimal point, without sign, unit or thousands separators. After `switchUnit` it has all decimals of the unit, such as `500.00`.
   - `switchUnit` rounds down in both directions. Text that is not an amount stays as it is and is read again in the new unit. A `Part` stays the same, whichever unit is shown.
   - `event` sets `wholeBalance` only for `Max` of a sell. SM-5 checks the minimum and the balance, not the ticket.
   - No change at all: a share that rounds down to 0, a unit switch that is too large for the sum, a paste of nothing or only spaces, and a tap on the side that is already open.
   - A typed second decimal point stays in the text, which then is not an amount. Dropping it would guess.
   - A refused paste keeps its text as it was pasted. A later unit switch never reads it as typed.
   - While that text has a character that typing would drop, every edit of it is read by the rules for a paste (F-98). Otherwise "1,50" pasted in the US would become $15 after one character is deleted.
   - `changeRegion` swaps only the decimal point, also in text that is not an amount.

**Where the ideas come from:** Binance Spot has Buy and Sell tabs, an order type, amount, percentages, available balance and a "Buy BTC" button. Coinbase Advanced keeps price, candles and Buy/Sell on one screen. The colours and layout are our own.

7. **After Review, `PaperTrader` gives the sheet its next step, and the screen only draws it.** Names for the test writer, all in `app/`:

   ```kotlin
   val order: StateFlow<OrderStep?>   // null while the ticket shows, or nothing at all
   val banner: StateFlow<OrderStep?>  // Filled or Failed, and only while the sheet is closed (F-62)

   sealed interface OrderStep {
       data class Confirm(
           val side: Side,
           val market: PriceCard,           // stands still at the order's price while saving
           val quantity: TicketNumber,
           val total: TicketNumber,
           val usdAfter: TicketNumber?,     // null shows "--"
           val btcAfter: TicketNumber?,
           val isConfirmOn: Boolean,
           val isPlacing: Boolean,          // Submitting. The 0.3 s before its spinner belong to the screen
           val problem: OrderProblem?,      // ConfirmOff
       ) : OrderStep
       data class Filled(                   // only values of the saved trade
           val side: Side, val quantity: String, val price: String, val total: String,
           val time: String, val usd: String, val btc: String,
       ) : OrderStep
       data class Failed(
           val problem: OrderProblem,
           val balances: BalanceTexts?,     // null for NotSure, which never says "unchanged"
       ) : OrderStep
   }

   sealed interface OrderProblem {
       data class Short(val missing: String) : OrderProblem   // "$0.10", or BTC for a sell
       data object UnderMinimum : OrderProblem
       data object TooSmall : OrderProblem
       data object PriceNotLive : OrderProblem
       data object SaveFailed : OrderProblem
       data object NotSure : OrderProblem                     // Unknown
   }
   data class BalanceTexts(val usd: String, val btc: String)

   fun review()           // the button of the ticket
   fun confirm()
   fun backToTicket()     // Cancel, Try again and Change amount: the amount stays
   fun hide()             // Hide, or swiped down while placing: the order goes on
   fun closeOrder()       // Done and Close
   fun openResult()       // a tap on the banner
   fun bannerSeen()       // it left by itself or was swiped up, which counts as Dismiss
   fun checkNow()
   ```

   - `quantity` and `total` have the signs of the receipt in F-19: `+` for what comes in, `-` for what goes out.
   - Kotlin knows whether the sheet is open, so a result goes to `order` or to `banner`, never to both. The screen counts the banner's 4 s, because only it knows about VoiceOver.
   - `openTicket` while an order runs, or its result was not seen, opens that order instead (F-61).
   - `OrderEngine.checkSaved()` returns whether the look-up worked. If not, `checkNow` sends `ReadFailed` to SM-1, and the next one opens the database again (3.1a).

## Risks / Trade-offs

- [The price moves between looking and tapping] → The user is told that the final price is set at Confirm, and the receipt shows it.
- [Many states] → Every cell of SM-5 has a test, and MT-4 plays random orders of events.
