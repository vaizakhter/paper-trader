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
// one function per SM-5: old state and event in, new state out (K-3)
fun nextOrderState(state: OrderState, event: OrderEvent): OrderState

class OrderEngine(price: LivePrice, ledger: Ledger, ids: Ids) {
    val state: StateFlow<OrderState>
    suspend fun execute(order: OrderRequest): SaveResult   // filled, not filled or unknown (F-59)
}
```

2. **The engine belongs to the app, not to the sheet.** That is why closing the sheet cannot stop an order.
3. **A confirmation step, although it adds a tap.** It shows the live price and what the balances will be. Without it, a wrong tap trades at once.
4. **The engine does not decide on a missing price.** It passes the result of `takePrice` to `Ledger.save`, even when it is null. The ledger checks the key first, so a finished order returns its saved result (F-66).
5. **After an unclear save, look for the key.** Sending the order again was rejected, because it is the one way to trade twice.

**Where the ideas come from:** Binance Spot has Buy and Sell tabs, an order type, amount, percentages, available balance and a "Buy BTC" button. Coinbase Advanced keeps price, candles and Buy/Sell on one screen. The colours and layout are our own.

## Risks / Trade-offs

- [The price moves between looking and tapping] → The user is told that the final price is set at Confirm, and the receipt shows it.
- [Many states] → Every cell of SM-5 has a test, and MT-4 plays random orders of events.
